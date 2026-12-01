package com.vickyplay.app.ui

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.fragment.app.Fragment
import com.vickyplay.app.BuildConfig
import com.vickyplay.app.R
import com.vickyplay.app.data.Prefs

class SettingsFragment : Fragment(R.layout.fragment_settings) {

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val ctx = requireContext()

        view.findViewById<TextView>(R.id.versionText).text =
            getString(R.string.settings_version, BuildConfig.VERSION_NAME)

        val darkSwitch = view.findViewById<SwitchCompat>(R.id.darkSwitch)
        darkSwitch.isChecked = Prefs.isDark(ctx)
        darkSwitch.setOnCheckedChangeListener { _, checked ->
            Prefs.setThemeMode(
                ctx,
                if (checked) Prefs.THEME_DARK else Prefs.THEME_LIGHT,
            )
        }
    }
}
