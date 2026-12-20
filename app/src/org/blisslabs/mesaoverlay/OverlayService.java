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

package org.blisslabs.mesaoverlay;

import android.app.ActivityManager;
import android.app.IProcessObserver;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemProperties;
import android.provider.Settings;
import android.util.Log;
import android.widget.Toast;

import androidx.preference.PreferenceManager;

import java.util.Collections;
import java.util.Locale;
import java.util.Set;

public class OverlayService extends Service {

    private static final String TAG = "MesaOverlay";

    public static final String ACTION_UPDATE = "UPDATE";
    public static final String EXTRA_FROM_BOOT = "from_boot";

    public static final String PERSIST_ENABLED = "persist.bliss.mesaoverlay.enabled";
    public static final String PROP_DAEMON_STATUS = "init.svc.mesa_overlay_daemon";
    public static final String DAEMON_SERVICE_NAME = "mesa_overlay_daemon";

    private static final String PROP_TARGET_APP = "debug.bliss.vulkan.layer.app";
    private static final String PROP_LAYER_NAME = "debug.bliss.vulkan.layer.name";
    private static final String PROP_LAYER_LIB = "debug.bliss.vulkan.layer.lib";
    private static final String PROP_OVERLAY_CONFIG = "debug.mesa.vk.layer.mesa.overlay.config";

    private static final String MESA_LAYER_NAME = "VK_LAYER_MESA_overlay";
    private static final String MESA_LAYER_LIB = "libVkLayer_MESA_overlay.so";

    private static final int PROP_VALUE_MAX = 91;
    private static final int MAX_CHUNKS = 999;
    private static final int MAX_CONFIG_LENGTH = 4095;

    public static final int DEFAULT_FPS_SAMPLING_PERIOD_MS = 500;
    public static final int MIN_FPS_SAMPLING_PERIOD_MS = 1;
    public static final int MAX_FPS_SAMPLING_PERIOD_MS = 60000;

    public static final int DEFAULT_DIMENSION_PX = 300;
    public static final int MIN_DIMENSION_PX = 1;
    public static final int MAX_DIMENSION_PX = 8192;

    private static final String[] BOOL_OPTS = {
        "device", "cpu", "cpu_task", "format", "fps", "frame", "frame_timing",
        "submit", "draw", "draw_indexed", "draw_indirect", "draw_indexed_indirect",
        "draw_indirect_count", "draw_indexed_indirect_count", "dispatch",
        "dispatch_indirect", "pipeline_graphics", "pipeline_compute", "pipeline_raytracing",
        "acquire", "acquire_timing", "present_timing", "vertices", "primitives",
        "vert_invocations", "geom_invocations", "geom_primitives", "clip_invocations",
        "clip_primitives", "frag_invocations", "tess_ctrl_patches", "tess_eval_invocations",
        "compute_invocations", "gpu_timing"
    };

    private ContentObserver mDevOptionsObserver;
    private IProcessObserver.Stub mProcessObserver;

    @Override
    public void onCreate() {
        super.onCreate();
        mDevOptionsObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
            @Override
            public void onChange(boolean selfChange) {
                updateProperties(true);
            }
        };
        getContentResolver().registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED),
                false, mDevOptionsObserver);

        mProcessObserver = new IProcessObserver.Stub() {
            @Override
            public void onForegroundActivitiesChanged(int pid, int uid, boolean foregroundActivities) {
                if (!foregroundActivities) {
                    return;
                }
                if (!isOverlayActive()) {
                    if (!SystemProperties.get(PROP_TARGET_APP, "").isEmpty()) {
                        setPropertySafe(PROP_TARGET_APP, "");
                    }
                    return;
                }
                String[] packages = getPackageManager().getPackagesForUid(uid);
                if (packages != null) {
                    SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(OverlayService.this);
                    Set<String> targetApps = prefs.getStringSet("target_app", Collections.emptySet());
                    String matchedPkg = "";
                    for (String pkg : packages) {
                        if (targetApps.contains(pkg)) {
                            matchedPkg = pkg;
                            break;
                        }
                    }
                    if (!matchedPkg.equals(SystemProperties.get(PROP_TARGET_APP, ""))) {
                        setPropertySafe(PROP_TARGET_APP, matchedPkg);
                    }
                }
            }

            @Override
            public void onForegroundServicesChanged(int pid, int uid, int serviceTypes) {}

            @Override
            public void onProcessDied(int pid, int uid) {}
        };
        try {
            ActivityManager.getService().registerProcessObserver(mProcessObserver);
        } catch (Exception e) {
            Log.e(TAG, "Failed to register process observer", e);
        }

        updateProperties(true);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
            updateProperties(true);
        } else if (ACTION_UPDATE.equals(intent.getAction())) {
            boolean fromBoot = intent.getBooleanExtra(EXTRA_FROM_BOOT, false);
            updateProperties(fromBoot);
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
                ActivityManager.getService().unregisterProcessObserver(mProcessObserver);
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

    private boolean isOverlayActive() {
        return SystemProperties.getBoolean(PERSIST_ENABLED, false) && isDevOptionsEnabled();
    }

    private void updateProperties(boolean suppressToast) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);

        if (isOverlayActive()) {
            Set<String> targetApps = prefs.getStringSet("target_app", Collections.emptySet());
            if (!targetApps.isEmpty()) {
                setPropertySafe(PROP_LAYER_NAME, MESA_LAYER_NAME);
                setPropertySafe(PROP_LAYER_LIB, MESA_LAYER_LIB);

                StringBuilder configBuilder = new StringBuilder();

                for (String opt : BOOL_OPTS) {
                    boolean defValue = opt.equals("device") || opt.equals("format")
                            || opt.equals("fps") || opt.equals("frame_timing");
                    boolean val = prefs.getBoolean("opt_" + opt, defValue);
                    if (val != defValue) {
                        appendOption(configBuilder, opt, val ? "1" : "0");
                    }
                }

                appendIntOption(configBuilder, "fps_sampling_period",
                        prefs.getString("custom_fps_sampling_period", ""),
                        DEFAULT_FPS_SAMPLING_PERIOD_MS,
                        MIN_FPS_SAMPLING_PERIOD_MS, MAX_FPS_SAMPLING_PERIOD_MS);
                appendIntOption(configBuilder, "width",
                        prefs.getString("custom_width", ""),
                        DEFAULT_DIMENSION_PX,
                        MIN_DIMENSION_PX, MAX_DIMENSION_PX);
                appendIntOption(configBuilder, "height",
                        prefs.getString("custom_height", ""),
                        DEFAULT_DIMENSION_PX,
                        MIN_DIMENSION_PX, MAX_DIMENSION_PX);

                String position = prefs.getString("custom_position", "");
                if ("top-right".equals(position)
                        || "bottom-left".equals(position)
                        || "bottom-right".equals(position)) {
                    appendOption(configBuilder, "position", position);
                }

                boolean noDisplay = prefs.getBoolean("custom_no_display", false);
                if (noDisplay) {
                    appendOption(configBuilder, "no_display", "1");
                }

                writeConfigProperty(PROP_OVERLAY_CONFIG, configBuilder.toString());

                boolean isCpuViewEnabled = prefs.getBoolean("opt_cpu", false);
                String svcStatus = SystemProperties.get(PROP_DAEMON_STATUS, "stopped");
                if (isCpuViewEnabled && !"running".equals(svcStatus) && !"restarting".equals(svcStatus)) {
                    setPropertySafe("ctl.start", DAEMON_SERVICE_NAME);
                    if (!suppressToast) {
                        new Handler(Looper.getMainLooper()).post(() ->
                                Toast.makeText(getApplicationContext(),
                                        getString(R.string.starting_daemon_for_cpu),
                                        Toast.LENGTH_SHORT).show()
                        );
                    }
                }
                return;
            }
        }

        clearProperties();
    }

    private static void appendOption(StringBuilder builder, String key, String value) {
        if (builder.length() > 0) {
            builder.append(',');
        }
        builder.append(key).append('=').append(value);
    }

    private static void appendIntOption(StringBuilder builder, String opt, String rawVal,
            int defaultVal, int minVal, int maxVal) {
        if (rawVal == null) {
            return;
        }
        String trimmed = rawVal.trim();
        if (trimmed.isEmpty()) {
            return;
        }
        try {
            int parsed = Integer.parseInt(trimmed);
            if (parsed >= minVal && parsed <= maxVal && parsed != defaultVal) {
                appendOption(builder, opt, Integer.toString(parsed));
            }
        } catch (NumberFormatException e) {
            Log.w(TAG, "Ignoring invalid integer for " + opt + ": " + rawVal);
        }
    }

    private void writeConfigProperty(String baseKey, String configStr) {
        if (configStr.length() > MAX_CONFIG_LENGTH) {
            Log.w(TAG, "Config length " + configStr.length()
                    + " exceeds Mesa limit " + MAX_CONFIG_LENGTH + ", truncating");
            configStr = configStr.substring(0, MAX_CONFIG_LENGTH);
        }

        if (configStr.length() > PROP_VALUE_MAX) {
            int totalChunks = (configStr.length() + PROP_VALUE_MAX - 1) / PROP_VALUE_MAX;
            for (int i = 0; i < totalChunks && i < MAX_CHUNKS; i++) {
                int start = i * PROP_VALUE_MAX;
                int end = Math.min(start + PROP_VALUE_MAX, configStr.length());
                String chunk = configStr.substring(start, end);
                String suffix = String.format(Locale.US, ".%03d", i + 1);
                setPropertySafe(baseKey + suffix, chunk);
            }
            // Clear all stale trailing chunks so Mesa does not see a hole or old tail.
            clearChunksFrom(baseKey, totalChunks + 1);
            // Clear the plain property so only one representation is active.
            setPropertySafe(baseKey, "");
        } else {
            setPropertySafe(baseKey, configStr);
            clearChunksFrom(baseKey, 1);
        }
    }

    private void clearChunksFrom(String baseKey, int startIndex) {
        for (int n = startIndex; n <= MAX_CHUNKS; n++) {
            String key = baseKey + String.format(Locale.US, ".%03d", n);
            if (!SystemProperties.get(key, "").isEmpty()) {
                setPropertySafe(key, "");
            } else {
                // Probe n + 1 (matching Mesa's hole detector) so any pre-existing hole is cleaned up.
                if (n < MAX_CHUNKS) {
                    String nextKey = baseKey + String.format(Locale.US, ".%03d", n + 1);
                    if (!SystemProperties.get(nextKey, "").isEmpty()) {
                        continue;
                    }
                }
                break;
            }
        }
    }

    private void clearProperties() {
        setPropertySafe(PROP_TARGET_APP, "");
        setPropertySafe(PROP_LAYER_NAME, "");
        setPropertySafe(PROP_LAYER_LIB, "");
        setPropertySafe(PROP_OVERLAY_CONFIG, "");
        clearChunksFrom(PROP_OVERLAY_CONFIG, 1);
    }

    public static boolean setPropertySafe(String key, String value) {
        try {
            SystemProperties.set(key, value);
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Failed to set property " + key, e);
            return false;
        }
    }
}
