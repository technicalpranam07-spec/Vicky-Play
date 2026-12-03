package com.vickyplay.app.ui.theme

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import com.vickyplay.app.R
import com.vickyplay.app.data.Prefs

object ThemeManager {
    const val VR = Prefs.THEME_VR
    const val DARK = Prefs.THEME_DARK
    const val LIGHT = Prefs.THEME_LIGHT

    fun current(context: Context): String = Prefs.themeName(context)

    fun set(context: Context, theme: String) {
        Prefs.setThemeName(context, theme)
    }

    fun isVr(context: Context): Boolean = Prefs.isVr(context)

    fun styleRes(context: Context): Int = when (current(context)) {
        LIGHT -> R.style.Theme_VickyPlay_Light
        DARK -> R.style.Theme_VickyPlay_Dark
        else -> R.style.Theme_VickyPlay
    }

    fun apply(activity: Activity) {
        activity.setTheme(styleRes(activity))
    }

    fun color(context: Context, attr: Int): Int {
        val value = TypedValue()
        context.theme.resolveAttribute(attr, value, true)
        return value.data
    }

    fun accent(context: Context): Int = color(context, R.attr.vpAccent)
    fun text(context: Context): Int = color(context, R.attr.vpText)

    fun applyBackground(view: View?) {
        val target = view ?: return
        val context = target.context
        if (!isVr(context)) return
        if (target.background is NeonBackgroundDrawable) return
        target.background = NeonBackgroundDrawable()
    }

    fun setBackgroundActive(view: View?, active: Boolean) {
        val background = view?.background ?: return
        if (background is NeonBackgroundDrawable) {
            background.setVisible(active, false)
        }
    }

    fun styleCard(view: View) {
        val context = view.context
        if (!isVr(context)) return
        if (view.getTag(R.id.vp_neon_card) is NeonCardDrawable) return

        val card = NeonCardDrawable()
        val rippleColor = (context.getColor(R.color.vr_accent) and 0x00FFFFFF) or 0x33000000
        val ripple = RippleDrawable(ColorStateList.valueOf(rippleColor), card, null)
        view.background = ripple
        view.setTag(R.id.vp_neon_card, card)
        view.elevation = dp(context, 2f)
        attachPress(view)
    }

    fun attachPress(view: View) {
        if (view.getTag(R.id.vp_neon_card) == null) return
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.animate()
                    .scaleX(0.975f)
                    .scaleY(0.975f)
                    .setDuration(90L)
                    .start()

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(140L)
                    .start()
            }
            false
        }
    }

    fun dp(context: Context, value: Float): Float =
        value * context.resources.displayMetrics.density
}
