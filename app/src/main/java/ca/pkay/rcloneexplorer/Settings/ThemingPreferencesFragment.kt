package ca.pkay.rcloneexplorer.Settings

import android.content.SharedPreferences
import android.os.Bundle
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceManager
import androidx.preference.SwitchPreferenceCompat
import ca.pkay.rcloneexplorer.Activities.SettingsActivity
import ca.pkay.rcloneexplorer.R
import com.google.android.material.color.DynamicColors

class ThemingPreferencesFragment : PreferenceFragmentCompat(),
    SharedPreferences.OnSharedPreferenceChangeListener {

    private lateinit var sharedPreferences: SharedPreferences

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.settings_theming_preferences, rootKey)
        sharedPreferences = PreferenceManager.getDefaultSharedPreferences(requireContext())
        requireActivity().title = getString(R.string.look_and_feel)

        val new = getString(R.string.pref_key_theme)
        val old = getString(R.string.pref_key_theme_old)

        if (sharedPreferences.contains(old)) {
            sharedPreferences.edit()
                .putString(new, sharedPreferences.getString(new, "0"))
                .remove(old)
                .apply()
        }

        val dynamicPref = findPreference<SwitchPreferenceCompat>(getString(R.string.pref_key_dynamic_colors))
        if (dynamicPref != null && !DynamicColors.isDynamicColorAvailable()) {
            dynamicPref.isVisible = false
        }

        sharedPreferences.registerOnSharedPreferenceChangeListener(this)
    }

    override fun onDestroy() {
        if (::sharedPreferences.isInitialized) {
            sharedPreferences.unregisterOnSharedPreferenceChangeListener(this)
        }
        super.onDestroy()
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        val host = activity ?: return
        if (key == host.getString(R.string.pref_key_theme) ||
            key == host.getString(R.string.pref_key_dynamic_colors) ||
            key == host.getString(R.string.pref_key_amoled_dark)
        ) {
            (host as? SettingsActivity)?.markThemeChanged()
            host.recreate()
        }
    }

}