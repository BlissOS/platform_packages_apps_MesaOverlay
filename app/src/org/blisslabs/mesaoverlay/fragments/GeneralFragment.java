package org.blisslabs.mesaoverlay.fragments;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemProperties;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.SwitchPreference;

import org.blisslabs.mesaoverlay.OverlayService;
import org.blisslabs.mesaoverlay.R;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public class GeneralFragment extends PreferenceFragmentCompat implements SharedPreferences.OnSharedPreferenceChangeListener {
    
    private static final String PERSIST_ENABLED = "persist.bliss.mesaoverlay.enabled";

    private SwitchPreference mEnableOverlayPref;
    private androidx.preference.MultiSelectListPreference mTargetAppPref;
    private SwitchPreference mEnableDaemonPref;
    private Preference mDaemonStatusPref;
    
    private final Handler mHandler = new Handler(Looper.getMainLooper());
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
        
        populateAppList();
        
        // Load current state
        boolean isEnabled = SystemProperties.getBoolean(PERSIST_ENABLED, false);
        mEnableOverlayPref.setChecked(isEnabled);

        java.util.Set<String> currentApps = getPreferenceManager().getSharedPreferences().getStringSet("target_app", java.util.Collections.emptySet());
        if (!currentApps.isEmpty()) {
            mTargetAppPref.setSummary(getContext().getString(R.string.apps_selected, currentApps.size()));
        } else {
            mTargetAppPref.setSummary(getContext().getString(R.string.not_set));
        }
        
        updateDaemonStatus();
        
        // Start the service if not running
        Intent serviceIntent = new Intent(getContext(), OverlayService.class);
        getContext().startService(serviceIntent);
    }
    
    private void updateDaemonStatus() {
        if (mDaemonStatusPref == null) return;
        String status = SystemProperties.get("init.svc.mesa_overlay_daemon", "stopped");
        if ("running".equals(status)) {
            mDaemonStatusPref.setSummary(getContext().getString(R.string.daemon_status_running));
            if (mEnableDaemonPref != null && !mEnableDaemonPref.isChecked()) {
                mEnableDaemonPref.setChecked(true);
            }
        } else {
            mDaemonStatusPref.setSummary(getContext().getString(R.string.daemon_status_stopped));
            if (mEnableDaemonPref != null && mEnableDaemonPref.isChecked()) {
                mEnableDaemonPref.setChecked(false);
            }
        }
    }
    
    private void populateAppList() {
        PackageManager pm = getContext().getPackageManager();
        List<ApplicationInfo> packages = pm.getInstalledApplications(PackageManager.GET_META_DATA);
        
        List<AppEntry> apps = new ArrayList<>();
        for (ApplicationInfo info : packages) {
            if (pm.getLaunchIntentForPackage(info.packageName) != null) {
                apps.add(new AppEntry(info.loadLabel(pm).toString(), info.packageName));
            }
        }
        
        Collections.sort(apps, new Comparator<AppEntry>() {
            @Override
            public int compare(AppEntry o1, AppEntry o2) {
                return o1.label.compareToIgnoreCase(o2.label);
            }
        });
        
        CharSequence[] entries = new CharSequence[apps.size()];
        CharSequence[] entryValues = new CharSequence[apps.size()];
        for (int i = 0; i < apps.size(); i++) {
            entries[i] = apps.get(i).label;
            entryValues[i] = apps.get(i).packageName;
        }
        
        mTargetAppPref.setEntries(entries);
        mTargetAppPref.setEntryValues(entryValues);
    }

    private static class AppEntry {
        String label;
        String packageName;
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
    public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
        if ("enable_overlay".equals(key)) {
            boolean enabled = sharedPreferences.getBoolean("enable_overlay", false);
            SystemProperties.set(PERSIST_ENABLED, enabled ? "true" : "false");
        }
        
        if ("enable_daemon".equals(key)) {
            boolean enabled = sharedPreferences.getBoolean("enable_daemon", false);
            if (!enabled) {
                boolean isCpuViewEnabled = sharedPreferences.getBoolean("opt_cpu", false);
                if (isCpuViewEnabled) {
                    new Handler(Looper.getMainLooper()).post(() -> 
                        android.widget.Toast.makeText(getContext(), 
                        getContext().getString(R.string.warning_disable_cpu_load), 
                        android.widget.Toast.LENGTH_LONG).show()
                    );
                    if (mEnableDaemonPref != null) {
                        mEnableDaemonPref.setChecked(true);
                    }
                    return;
                }
            }
            SystemProperties.set(enabled ? "ctl.start" : "ctl.stop", "mesa_overlay_daemon");
        }
        
        if ("target_app".equals(key)) {
            java.util.Set<String> targetApps = sharedPreferences.getStringSet("target_app", java.util.Collections.emptySet());
            if (targetApps.isEmpty()) {
                mTargetAppPref.setSummary(getContext().getString(R.string.not_set));
            } else {
                mTargetAppPref.setSummary(getContext().getString(R.string.apps_selected, targetApps.size()));
            }
        }
        
        // Notify service to update properties
        Intent serviceIntent = new Intent(getContext(), OverlayService.class);
        serviceIntent.setAction("UPDATE");
        getContext().startService(serviceIntent);
    }
}
