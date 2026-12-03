package com.vickyplay.app.data

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate

object Prefs {
    private const val FILE = "vicky_prefs"
    private const val KEY_THEME = "theme_mode"
    private const val KEY_THEME_NAME = "theme_name"

    const val THEME_VR = "vr"
    const val THEME_DARK = "dark"
    const val THEME_LIGHT = "light"

    private val LEGACY_DARK = AppCompatDelegate.MODE_NIGHT_YES
    private val LEGACY_LIGHT = AppCompatDelegate.MODE_NIGHT_NO

    private fun sp(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun themeName(context: Context): String {
        val prefs = sp(context)
        prefs.getString(KEY_THEME_NAME, null)?.let { return it }
        if (!prefs.contains(KEY_THEME)) return THEME_VR
        return when (prefs.getInt(KEY_THEME, LEGACY_DARK)) {
            LEGACY_LIGHT -> THEME_LIGHT
            else -> THEME_DARK
        }
    }

    fun setThemeName(context: Context, name: String) {
        sp(context).edit()
            .putString(KEY_THEME_NAME, name)
            .putInt(KEY_THEME, if (name == THEME_LIGHT) LEGACY_LIGHT else LEGACY_DARK)
            .apply()
    }

    fun isVr(context: Context): Boolean = themeName(context) == THEME_VR

    fun isLight(context: Context): Boolean = themeName(context) == THEME_LIGHT
}
