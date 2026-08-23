package org.blisslabs.mesaoverlay;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemProperties;
import android.provider.Settings;
import androidx.preference.PreferenceManager;

public class OverlayService extends Service {

    private static final String PROP_TARGET_APP = "debug.bliss.vulkan.layer.app";
    private static final String PROP_LAYER_NAME = "debug.bliss.vulkan.layer.name";
    private static final String PROP_LAYER_LIB = "debug.bliss.vulkan.layer.lib";
    private static final String PROP_OVERLAY_CONFIG = "debug.mesa.vk.layer.mesa.overlay.config";
    private static final String PROP_OVERLAY_CONFIG_ALT = "debug.mesa.vk.mesa.overlay.config";
    
    private static final String MESA_LAYER_NAME = "VK_LAYER_MESA_overlay";
    private static final String MESA_LAYER_LIB = "libVkLayer_MESA_overlay.so";
    private static final String PERSIST_ENABLED = "persist.bliss.mesaoverlay.enabled";

    private ContentObserver mDevOptionsObserver;

    private android.app.IProcessObserver.Stub mProcessObserver;

    @Override
    public void onCreate() {
        super.onCreate();
        mDevOptionsObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
            @Override
            public void onChange(boolean selfChange) {
                updateProperties();
            }
        };
        getContentResolver().registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED),
                false, mDevOptionsObserver);
                
        mProcessObserver = new android.app.IProcessObserver.Stub() {
            @Override
            public void onForegroundActivitiesChanged(int pid, int uid, boolean foregroundActivities) {
                if (foregroundActivities) {
                    String[] packages = getPackageManager().getPackagesForUid(uid);
                    if (packages != null) {
                        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(OverlayService.this);
                        java.util.Set<String> targetApps = prefs.getStringSet("target_app", java.util.Collections.emptySet());
                        boolean found = false;
                        for (String pkg : packages) {
                            if (targetApps.contains(pkg)) {
                                SystemProperties.set(PROP_TARGET_APP, pkg);
                                found = true;
                                break;
                            }
                        }
                        if (!found) {
                            SystemProperties.set(PROP_TARGET_APP, "");
                        }
                    }
                }
            }
            @Override
            public void onForegroundServicesChanged(int pid, int uid, int serviceTypes) {}
            @Override
            public void onProcessDied(int pid, int uid) {}
        };
        try {
            android.app.ActivityManager.getService().registerProcessObserver(mProcessObserver);
        } catch (Exception e) {
            android.util.Log.e("MesaOverlay", "Failed to register process observer", e);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && "UPDATE".equals(intent.getAction())) {
            updateProperties();
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (mDevOptionsObserver != null) {
            getContentResolver().unregisterContentObserver(mDevOptionsObserver);
        }
        if (mProcessObserver != null) {
            try {
                android.app.ActivityManager.getService().unregisterProcessObserver(mProcessObserver);
            } catch (Exception e) {
                // ignore
            }
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private boolean isDevOptionsEnabled() {
        return Settings.Global.getInt(getContentResolver(), Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) != 0;
    }

    private void updateProperties() {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        boolean isEnabled = SystemProperties.getBoolean(PERSIST_ENABLED, false);
        boolean isDevEnabled = isDevOptionsEnabled();

        if (isEnabled && isDevEnabled) {
            java.util.Set<String> targetApps = prefs.getStringSet("target_app", java.util.Collections.emptySet());
            if (!targetApps.isEmpty()) {
                SystemProperties.set(PROP_LAYER_NAME, MESA_LAYER_NAME);
                SystemProperties.set(PROP_LAYER_LIB, MESA_LAYER_LIB);
                
                StringBuilder configBuilder = new StringBuilder();
                
                String[] boolOpts = {
                    "device", "cpu", "cpu_task", "format", "fps", "frame", "frame_timing", 
                    "submit", "draw", "draw_indexed", "draw_indirect", "draw_indexed_indirect", 
                    "draw_indirect_count", "draw_indexed_indirect_count", "dispatch", 
                    "dispatch_indirect", "pipeline_graphics", "pipeline_compute", "pipeline_raytracing", 
                    "acquire", "acquire_timing", "present_timing", "vertices", "primitives", 
                    "vert_invocations", "geom_invocations", "geom_primitives", "clip_invocations", 
                    "clip_primitives", "frag_invocations", "tess_ctrl_patches", "tess_eval_invocations", 
                    "compute_invocations", "gpu_timing"
                };
                
                for (String opt : boolOpts) {
                    boolean defValue = opt.equals("device") || opt.equals("format") || 
                                       opt.equals("fps") || opt.equals("frame_timing");
                    boolean val = prefs.getBoolean("opt_" + opt, defValue);
                    if (val != defValue) {
                        if (configBuilder.length() > 0) configBuilder.append(",");
                        configBuilder.append(opt).append("=").append(val ? "1" : "0");
                    }
                }

                String[] customStrOpts = {
                    "fps_sampling_period", "width", "height"
                };
                for (String opt : customStrOpts) {
                    String val = prefs.getString("custom_" + opt, "");
                    boolean defValueStr = (opt.equals("width") && "300".equals(val)) ||
                                          (opt.equals("height") && "300".equals(val)) ||
                                          (opt.equals("fps_sampling_period") && "500".equals(val));
                    if (!val.isEmpty() && !defValueStr) {
                        if (configBuilder.length() > 0) configBuilder.append(",");
                        configBuilder.append(opt).append("=").append(val);
                    }
                }
                
                String position = prefs.getString("custom_position", "");
                if (!position.isEmpty() && !"top-left".equals(position)) {
                    if (configBuilder.length() > 0) configBuilder.append(",");
                    configBuilder.append("position=").append(position);
                }
                
                boolean noDisplay = prefs.getBoolean("custom_no_display", false);
                if (noDisplay) {
                    if (configBuilder.length() > 0) configBuilder.append(",");
                    configBuilder.append("no_display=1");
                }
                
                String configStr = configBuilder.toString();
                if (configStr.length() > 91) {
                    configStr = configStr.substring(0, 91);
                    new Handler(Looper.getMainLooper()).post(() -> 
                        android.widget.Toast.makeText(OverlayService.this, 
                        "Warning: MesaOverlay config exceeded 91 characters and was truncated!", 
                        android.widget.Toast.LENGTH_LONG).show()
                    );
                }
                
                boolean isCpuViewEnabled = prefs.getBoolean("opt_cpu", false);
                String svcStatus = SystemProperties.get("init.svc.mesa_overlay_daemon", "stopped");
                if (isCpuViewEnabled && !"running".equals(svcStatus)) {
                    SystemProperties.set("ctl.start", "mesa_overlay_daemon");
                    prefs.edit().putBoolean("enable_daemon", true).apply();
                    
                    // The daemon might take a second to start. If this was a manual UI change,
                    // we can warn them it wasn't running.
                    new Handler(Looper.getMainLooper()).post(() -> 
                        android.widget.Toast.makeText(OverlayService.this, 
                        "Starting daemon for CPU metrics...", 
                        android.widget.Toast.LENGTH_SHORT).show()
                    );
                }
                
                SystemProperties.set(PROP_OVERLAY_CONFIG, configStr);
                SystemProperties.set(PROP_OVERLAY_CONFIG_ALT, configStr);
            } else {
                clearProperties();
            }
        } else {
            clearProperties();
        }
    }

    private void clearProperties() {
        SystemProperties.set(PROP_TARGET_APP, "");
        SystemProperties.set(PROP_LAYER_NAME, "");
        SystemProperties.set(PROP_LAYER_LIB, "");
        SystemProperties.set(PROP_OVERLAY_CONFIG, "");
        SystemProperties.set(PROP_OVERLAY_CONFIG_ALT, "");
    }
}
