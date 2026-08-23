package org.blisslabs.mesaoverlay.fragments;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.SystemProperties;
import androidx.preference.ListPreference;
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

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.mesaoverlay_general, rootKey);
        
        mEnableOverlayPref = findPreference("enable_overlay");
        mTargetAppPref = findPreference("target_app");
        
        populateAppList();
        
        // Load current state
        boolean isEnabled = SystemProperties.getBoolean(PERSIST_ENABLED, false);
        mEnableOverlayPref.setChecked(isEnabled);

        java.util.Set<String> currentApps = getPreferenceManager().getSharedPreferences().getStringSet("target_app", java.util.Collections.emptySet());
        if (!currentApps.isEmpty()) {
            mTargetAppPref.setSummary(currentApps.size() + " apps selected");
        } else {
            mTargetAppPref.setSummary("Not set");
        }
        
        // Start the service if not running
        Intent serviceIntent = new Intent(getContext(), OverlayService.class);
        getContext().startService(serviceIntent);
    }
    
    private void populateAppList() {
        PackageManager pm = getContext().getPackageManager();
        List<ApplicationInfo> packages = pm.getInstalledApplications(PackageManager.GET_META_DATA);
        
        List<AppEntry> apps = new ArrayList<>();
        for (ApplicationInfo info : packages) {
            // Only show apps with a launcher intent or third party apps (simplification)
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
    }

    @Override
    public void onPause() {
        super.onPause();
        getPreferenceManager().getSharedPreferences().unregisterOnSharedPreferenceChangeListener(this);
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
        if ("enable_overlay".equals(key)) {
            boolean enabled = sharedPreferences.getBoolean("enable_overlay", false);
            SystemProperties.set(PERSIST_ENABLED, enabled ? "true" : "false");
        }
        
        if ("target_app".equals(key)) {
            java.util.Set<String> targetApps = sharedPreferences.getStringSet("target_app", java.util.Collections.emptySet());
            if (targetApps.isEmpty()) {
                mTargetAppPref.setSummary("Not set");
            } else {
                mTargetAppPref.setSummary(targetApps.size() + " apps selected");
            }
        }
        
        // Notify service to update properties
        Intent serviceIntent = new Intent(getContext(), OverlayService.class);
        serviceIntent.setAction("UPDATE");
        getContext().startService(serviceIntent);
    }
}
