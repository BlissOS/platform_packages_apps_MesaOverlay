package org.blisslabs.mesaoverlay.fragments;

import android.os.Bundle;
import androidx.preference.PreferenceFragmentCompat;
import org.blisslabs.mesaoverlay.R;

public class MesaOverlayMainFragment extends PreferenceFragmentCompat {
    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.mesaoverlay_main, rootKey);
    }
}
