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
import android.os.Bundle;
import android.text.InputType;
import android.widget.Toast;

import androidx.preference.EditTextPreference;
import androidx.preference.PreferenceFragmentCompat;

import org.blisslabs.mesaoverlay.OverlayService;
import org.blisslabs.mesaoverlay.R;

public class ConfigurationFragment extends PreferenceFragmentCompat
        implements SharedPreferences.OnSharedPreferenceChangeListener {

    private EditTextPreference mFpsSamplingPeriodPref;
    private EditTextPreference mWidthPref;
    private EditTextPreference mHeightPref;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.mesaoverlay_configuration, rootKey);

        mFpsSamplingPeriodPref = findPreference("custom_fps_sampling_period");
        mWidthPref = findPreference("custom_width");
        mHeightPref = findPreference("custom_height");

        configureNumericPref(mFpsSamplingPeriodPref,
                OverlayService.DEFAULT_FPS_SAMPLING_PERIOD_MS,
                OverlayService.MIN_FPS_SAMPLING_PERIOD_MS,
                OverlayService.MAX_FPS_SAMPLING_PERIOD_MS,
                R.string.summary_ms_default, R.string.summary_ms_value);
        configureNumericPref(mWidthPref,
                OverlayService.DEFAULT_DIMENSION_PX,
                OverlayService.MIN_DIMENSION_PX,
                OverlayService.MAX_DIMENSION_PX,
                R.string.summary_px_default, R.string.summary_px_value);
        configureNumericPref(mHeightPref,
                OverlayService.DEFAULT_DIMENSION_PX,
                OverlayService.MIN_DIMENSION_PX,
                OverlayService.MAX_DIMENSION_PX,
                R.string.summary_px_default, R.string.summary_px_value);
    }

    private void configureNumericPref(EditTextPreference pref,
            int defaultVal, int minVal, int maxVal,
            int defaultSummaryRes, int valueSummaryRes) {
        if (pref == null) {
            return;
        }
        pref.setOnBindEditTextListener(editText -> {
            editText.setInputType(InputType.TYPE_CLASS_NUMBER);
            if (editText.getText() != null) {
                editText.setSelection(editText.getText().length());
            }
        });

        updateNumericSummary(pref, pref.getText(), defaultVal, defaultSummaryRes, valueSummaryRes);

        pref.setOnPreferenceChangeListener((preference, newValue) -> {
            String raw = newValue != null ? newValue.toString().trim() : "";
            if (raw.isEmpty()) {
                if (!raw.equals(newValue)) {
                    pref.setText("");
                    updateNumericSummary(pref, "", defaultVal, defaultSummaryRes, valueSummaryRes);
                    return false;
                }
                updateNumericSummary(pref, "", defaultVal, defaultSummaryRes, valueSummaryRes);
                return true;
            }
            try {
                int parsed = Integer.parseInt(raw);
                if (parsed < minVal || parsed > maxVal) {
                    showRangeError(minVal, maxVal);
                    return false;
                }
                String canonical = Integer.toString(parsed);
                if (!canonical.equals(newValue)) {
                    pref.setText(canonical);
                    updateNumericSummary(pref, canonical, defaultVal, defaultSummaryRes, valueSummaryRes);
                    return false;
                }
                updateNumericSummary(pref, canonical, defaultVal, defaultSummaryRes, valueSummaryRes);
                return true;
            } catch (NumberFormatException e) {
                showRangeError(minVal, maxVal);
                return false;
            }
        });
    }

    private void updateNumericSummary(EditTextPreference pref, String raw,
            int defaultVal, int defaultSummaryRes, int valueSummaryRes) {
        Context ctx = getContext();
        if (ctx == null || pref == null) {
            return;
        }
        String trimmed = raw != null ? raw.trim() : "";
        if (trimmed.isEmpty()) {
            pref.setSummary(ctx.getString(defaultSummaryRes, defaultVal));
            return;
        }
        try {
            int parsed = Integer.parseInt(trimmed);
            if (parsed == defaultVal) {
                pref.setSummary(ctx.getString(defaultSummaryRes, defaultVal));
            } else {
                pref.setSummary(ctx.getString(valueSummaryRes, parsed));
            }
        } catch (NumberFormatException e) {
            pref.setSummary(ctx.getString(defaultSummaryRes, defaultVal));
        }
    }

    private void showRangeError(int minVal, int maxVal) {
        Context ctx = getContext();
        if (ctx != null) {
            Toast.makeText(ctx.getApplicationContext(),
                    ctx.getString(R.string.invalid_number_range, minVal, maxVal),
                    Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        getPreferenceManager().getSharedPreferences().registerOnSharedPreferenceChangeListener(this);
    }

    @Override
    public void onPause() {
        getPreferenceManager().getSharedPreferences().unregisterOnSharedPreferenceChangeListener(this);
        super.onPause();
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
        Context ctx = getContext();
        if (ctx != null) {
            Intent serviceIntent = new Intent(ctx, OverlayService.class);
            serviceIntent.setAction(OverlayService.ACTION_UPDATE);
            ctx.startService(serviceIntent);
        }
    }
}
