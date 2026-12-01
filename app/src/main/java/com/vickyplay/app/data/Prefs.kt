package com.vickyplay.app.data

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate

object Prefs {
    private const val FILE = "vicky_prefs"
    private const val KEY_THEME = "theme_mode"

    const val THEME_DARK = AppCompatDelegate.MODE_NIGHT_YES
    const val THEME_LIGHT = AppCompatDelegate.MODE_NIGHT_NO

    private fun sp(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun themeMode(context: Context): Int = sp(context).getInt(KEY_THEME, THEME_DARK)

    fun isDark(context: Context): Boolean = themeMode(context) == THEME_DARK

    fun setThemeMode(context: Context, mode: Int) {
        sp(context).edit().putInt(KEY_THEME, mode).apply()
        AppCompatDelegate.setDefaultNightMode(mode)
    }

    fun applyTheme(context: Context) {
        AppCompatDelegate.setDefaultNightMode(themeMode(context))
    }
}
