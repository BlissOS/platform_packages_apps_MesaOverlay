/*
 * Copyright (C) 2026 BlissLabs
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.blisslabs.mesaoverlay.fragments;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.SystemProperties;
import android.widget.Toast;

import androidx.preference.MultiSelectListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.SwitchPreference;

import org.blisslabs.mesaoverlay.OverlayService;
import org.blisslabs.mesaoverlay.R;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class GeneralFragment extends PreferenceFragmentCompat
        implements SharedPreferences.OnSharedPreferenceChangeListener {

    private static final long DAEMON_TOGGLE_GRACE_MS = 1500L;

    private SwitchPreference mEnableOverlayPref;
    private MultiSelectListPreference mTargetAppPref;
    private SwitchPreference mEnableDaemonPref;
    private Preference mDaemonStatusPref;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private ExecutorService mAppListExecutor;
    private long mLastDaemonToggleTime = 0L;

    private final Runnable mStatusUpdater = new Runnable() {
        @Override
        public void run() {
            updateDaemonStatus();
            mHandler.postDelayed(this, 1000);
        }
    };

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.mesaoverlay_general, rootKey);

        mEnableOverlayPref = findPreference("enable_overlay");
        mTargetAppPref = findPreference("target_app");
        mEnableDaemonPref = findPreference("enable_daemon");
        mDaemonStatusPref = findPreference("daemon_status");

        if (mEnableOverlayPref != null) {
            boolean isEnabled = SystemProperties.getBoolean(OverlayService.PERSIST_ENABLED, false);
            mEnableOverlayPref.setChecked(isEnabled);
            mEnableOverlayPref.setOnPreferenceChangeListener((pref, newValue) -> {
                boolean enabled = Boolean.TRUE.equals(newValue);
                OverlayService.setPropertySafe(OverlayService.PERSIST_ENABLED, enabled ? "true" : "false");
                notifyOverlayService();
                return true;
            });
        }

        if (mEnableDaemonPref != null) {
            mEnableDaemonPref.setOnPreferenceChangeListener((pref, newValue) -> {
                boolean enabled = Boolean.TRUE.equals(newValue);
                SharedPreferences prefs = getPreferenceManager().getSharedPreferences();
                if (!enabled) {
                    boolean isOverlayEnabled = SystemProperties.getBoolean(
                            OverlayService.PERSIST_ENABLED, false);
                    boolean isCpuViewEnabled = prefs.getBoolean("opt_cpu", false);
                    if (isOverlayEnabled && isCpuViewEnabled) {
                        Context ctx = getContext();
                        if (ctx != null) {
                            Toast.makeText(ctx.getApplicationContext(),
                                    ctx.getString(R.string.warning_disable_cpu_load),
                                    Toast.LENGTH_LONG).show();
                        }
                        return false;
                    }
                }
                mLastDaemonToggleTime = SystemClock.elapsedRealtime();
                OverlayService.setPropertySafe(
                        enabled ? "ctl.start" : "ctl.stop",
                        OverlayService.DAEMON_SERVICE_NAME);
                return true;
            });
        }

        Set<String> currentApps = getPreferenceManager().getSharedPreferences()
                .getStringSet("target_app", Collections.emptySet());
        updateTargetAppSummary(currentApps);
        populateAppListAsync();

        updateDaemonStatus();

        // Ensure the service is running
        Context ctx = getContext();
        if (ctx != null) {
            ctx.startService(new Intent(ctx, OverlayService.class));
        }
    }

    private void updateDaemonStatus() {
        Context ctx = getContext();
        if (!isAdded() || ctx == null || mDaemonStatusPref == null) {
            return;
        }
        String status = SystemProperties.get(OverlayService.PROP_DAEMON_STATUS, "stopped");
        boolean isRunning = "running".equals(status);
        if (isRunning) {
            mDaemonStatusPref.setSummary(ctx.getString(R.string.daemon_status_running));
        } else if ("restarting".equals(status)) {
            mDaemonStatusPref.setSummary(ctx.getString(R.string.daemon_status_restarting));
        } else {
            mDaemonStatusPref.setSummary(ctx.getString(R.string.daemon_status_stopped));
        }

        long elapsedSinceToggle = SystemClock.elapsedRealtime() - mLastDaemonToggleTime;
        if (mEnableDaemonPref != null
                && (mLastDaemonToggleTime == 0L || elapsedSinceToggle > DAEMON_TOGGLE_GRACE_MS)
                && mEnableDaemonPref.isChecked() != isRunning) {
            mEnableDaemonPref.setChecked(isRunning);
        }
    }

    private void updateTargetAppSummary(Set<String> targetApps) {
        Context ctx = getContext();
        if (ctx == null || mTargetAppPref == null) {
            return;
        }
        if (targetApps == null || targetApps.isEmpty()) {
            mTargetAppPref.setSummary(ctx.getString(R.string.not_set));
        } else {
            int count = targetApps.size();
            mTargetAppPref.setSummary(
                    ctx.getResources().getQuantityString(R.plurals.apps_selected, count, count));
        }
    }

    private void populateAppListAsync() {
        Context ctx = getContext();
        if (ctx == null || mTargetAppPref == null) {
            return;
        }
        mTargetAppPref.setEnabled(false);
        final Context appContext = ctx.getApplicationContext();
        mAppListExecutor = Executors.newSingleThreadExecutor();
        mAppListExecutor.execute(() -> {
            PackageManager pm = appContext.getPackageManager();
            Intent launcherIntent = new Intent(Intent.ACTION_MAIN);
            launcherIntent.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> resolved = pm.queryIntentActivities(launcherIntent, 0);

            Map<String, String> uniqueApps = new HashMap<>();
            for (ResolveInfo info : resolved) {
                if (info.activityInfo == null) {
                    continue;
                }
                String pkg = info.activityInfo.packageName;
                if (!uniqueApps.containsKey(pkg)) {
                    CharSequence label = info.loadLabel(pm);
                    uniqueApps.put(pkg, label != null ? label.toString() : pkg);
                }
            }

            List<AppEntry> apps = new ArrayList<>(uniqueApps.size());
            for (Map.Entry<String, String> entry : uniqueApps.entrySet()) {
                apps.add(new AppEntry(entry.getValue(), entry.getKey()));
            }
            Collections.sort(apps, (o1, o2) -> o1.label.compareToIgnoreCase(o2.label));

            CharSequence[] entries = new CharSequence[apps.size()];
            CharSequence[] entryValues = new CharSequence[apps.size()];
            for (int i = 0; i < apps.size(); i++) {
                entries[i] = apps.get(i).label;
                entryValues[i] = apps.get(i).packageName;
            }

            mHandler.post(() -> {
                if (!isAdded() || getContext() == null || mTargetAppPref == null) {
                    return;
                }
                mTargetAppPref.setEntries(entries);
                mTargetAppPref.setEntryValues(entryValues);

                // Prune uninstalled packages so the selected count stays accurate
                SharedPreferences prefs = getPreferenceManager().getSharedPreferences();
                Set<String> saved = prefs.getStringSet("target_app", Collections.emptySet());
                Set<String> valid = new HashSet<>();
                for (String pkg : saved) {
                    if (uniqueApps.containsKey(pkg)) {
                        valid.add(pkg);
                    }
                }
                if (valid.size() != saved.size()) {
                    mTargetAppPref.setValues(valid);
                    updateTargetAppSummary(valid);
                } else {
                    updateTargetAppSummary(saved);
                }
                mTargetAppPref.setEnabled(true);
            });
        });
    }

    private void notifyOverlayService() {
        Context ctx = getContext();
        if (ctx != null) {
            Intent serviceIntent = new Intent(ctx, OverlayService.class);
            serviceIntent.setAction(OverlayService.ACTION_UPDATE);
            ctx.startService(serviceIntent);
        }
    }

    private static class AppEntry {
        final String label;
        final String packageName;

        AppEntry(String label, String packageName) {
            this.label = label;
            this.packageName = packageName;
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        getPreferenceManager().getSharedPreferences().registerOnSharedPreferenceChangeListener(this);
        mHandler.post(mStatusUpdater);
    }

    @Override
    public void onPause() {
        super.onPause();
        getPreferenceManager().getSharedPreferences().unregisterOnSharedPreferenceChangeListener(this);
        mHandler.removeCallbacks(mStatusUpdater);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (mAppListExecutor != null) {
            mAppListExecutor.shutdownNow();
            mAppListExecutor = null;
        }
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
        if ("target_app".equals(key)) {
            Set<String> targetApps = sharedPreferences.getStringSet("target_app", Collections.emptySet());
            updateTargetAppSummary(targetApps);
            notifyOverlayService();
        }
    }
}
