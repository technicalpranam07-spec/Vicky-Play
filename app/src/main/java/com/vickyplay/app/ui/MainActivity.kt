package com.vickyplay.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.vickyplay.app.R
import com.vickyplay.app.playback.PlaybackService
import com.vickyplay.app.ui.theme.ThemeManager

class MainActivity : AppCompatActivity() {

    private var current = TAG_HOME

    private val tabs = listOf(
        Tab(TAG_HOME, R.id.navHome, R.id.navHomeIcon, R.id.navHomeText),
        Tab(TAG_AUDIO, R.id.navAudio, R.id.navAudioIcon, R.id.navAudioText),
        Tab(TAG_FAV, R.id.navFav, R.id.navFavIcon, R.id.navFavText),
        Tab(TAG_SETTINGS, R.id.navSettings, R.id.navSettingsIcon, R.id.navSettingsText),
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        ensureFragments()

        current = savedInstanceState?.getString(KEY_TAB) ?: TAG_HOME
        select(current, force = true)

        tabs.forEach { tab ->
            findViewById<android.view.View>(tab.containerId).setOnClickListener {
                select(tab.tag)
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (current != TAG_HOME) {
                    select(TAG_HOME)
                } else if (PlaybackService.instance?.isPlaying() == true) {
                    moveTaskToBack(true)
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        requestNotificationPermission()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(KEY_TAB, current)
        super.onSaveInstanceState(outState)
    }

    private fun ensureFragments() {
        val fm = supportFragmentManager
        if (fm.findFragmentByTag(TAG_HOME) != null) return
        fm.beginTransaction()
            .add(R.id.fragmentContainer, HomeFragment(), TAG_HOME)
            .add(R.id.fragmentContainer, AudioFragment(), TAG_AUDIO)
            .add(R.id.fragmentContainer, FavouriteFragment(), TAG_FAV)
            .add(R.id.fragmentContainer, SettingsFragment(), TAG_SETTINGS)
            .commitNow()
    }

    private fun select(tag: String, force: Boolean = false) {
        if (!force && current == tag) return
        val fm = supportFragmentManager
        val tx = fm.beginTransaction()
        tabs.forEach { tab ->
            val fragment: Fragment? = fm.findFragmentByTag(tab.tag)
            if (fragment != null) {
                if (tab.tag == tag) tx.show(fragment) else tx.hide(fragment)
            }
        }
        tx.commitNowAllowingStateLoss()
        current = tag
        updateNav(tag)
    }

    private fun updateNav(tag: String) {
        val selected = ThemeManager.accent(this)
        val unselected = ThemeManager.color(this, R.attr.vpTextDim)
        tabs.forEach { tab ->
            val isSelected = tab.tag == tag
            val color = if (isSelected) selected else unselected
            val icon = findViewById<ImageView>(tab.iconId)
            icon.setColorFilter(color)
            icon.animate()
                .scaleX(if (isSelected) 1.12f else 1f)
                .scaleY(if (isSelected) 1.12f else 1f)
                .setDuration(180L)
                .start()
            findViewById<TextView>(tab.textId).setTextColor(color)
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100)
        }
    }

    private data class Tab(val tag: String, val containerId: Int, val iconId: Int, val textId: Int)

    private companion object {
        const val TAG_HOME = "home"
        const val TAG_AUDIO = "audio"
        const val TAG_FAV = "fav"
        const val TAG_SETTINGS = "settings"
        const val KEY_TAB = "selected_tab"
    }
}
