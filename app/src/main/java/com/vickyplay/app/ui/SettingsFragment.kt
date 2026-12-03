package com.vickyplay.app.ui

import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import com.vickyplay.app.BuildConfig
import com.vickyplay.app.R
import com.vickyplay.app.ui.theme.ThemeManager

class SettingsFragment : Fragment(R.layout.fragment_settings) {

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val ctx = requireContext()

        ThemeManager.applyBackground(view.findViewById(R.id.root))

        view.findViewById<TextView>(R.id.versionText).text =
            getString(R.string.settings_version, BuildConfig.VERSION_NAME)

        bindTheme(view, ThemeManager.current(ctx), R.id.themeVr, R.id.checkVr, ThemeManager.VR)
        bindTheme(view, ThemeManager.current(ctx), R.id.themeDark, R.id.checkDark, ThemeManager.DARK)
        bindTheme(view, ThemeManager.current(ctx), R.id.themeLight, R.id.checkLight, ThemeManager.LIGHT)
    }

    private fun bindTheme(view: View, current: String, rowId: Int, checkId: Int, theme: String) {
        val row = view.findViewById<View>(rowId)
        val check = view.findViewById<ImageView>(checkId)
        val selected = current == theme
        row.isSelected = selected
        check.isVisible = selected
        row.setOnClickListener {
            if (ThemeManager.current(requireContext()) == theme) return@setOnClickListener
            ThemeManager.set(requireContext(), theme)
            requireActivity().recreate()
        }
    }

    override fun onStart() {
        super.onStart()
        ThemeManager.setBackgroundActive(view, !isHidden)
    }

    override fun onStop() {
        ThemeManager.setBackgroundActive(view, false)
        super.onStop()
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        ThemeManager.setBackgroundActive(view, !hidden)
    }
}
