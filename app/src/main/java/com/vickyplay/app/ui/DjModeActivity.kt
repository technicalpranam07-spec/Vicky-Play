package com.vickyplay.app.ui

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.vickyplay.app.R
import com.vickyplay.app.data.DjPresets
import com.vickyplay.app.data.DjSettings
import com.vickyplay.app.data.DjStore

class DjModeActivity : AppCompatActivity() {

    private var settings = DjSettings()
    private val rows = mutableListOf<Row>()
    private val chips = mutableListOf<TextView>()

    private lateinit var volumeBar: SeekBar
    private lateinit var volumeValue: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_dj_mode)

        settings = DjStore.settings.value

        volumeBar = findViewById(R.id.volumeBar)
        volumeValue = findViewById(R.id.volumeValue)

        findViewById<ImageView>(R.id.back).setOnClickListener { finish() }
        findViewById<TextView>(R.id.reset).setOnClickListener {
            DjStore.reset()
            settings = DjStore.settings.value
            bindAll()
        }

        volumeBar.max = 1000
        volumeBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                volumeValue.text = "$progress%"
                settings = settings.copy(volume = progress)
                DjStore.update(settings, persist = false)
            }

            override fun onStartTrackingTouch(sb: SeekBar) = Unit
            override fun onStopTrackingTouch(sb: SeekBar) = Unit
        })

        buildPresets()
        buildControls()
        bindAll()
    }

    override fun onStop() {
        super.onStop()
        DjStore.update(settings, persist = true)
    }

    private fun buildPresets() {
        val row = findViewById<LinearLayout>(R.id.presetRow)
        DjPresets.names.forEach { name ->
            val chip = TextView(this).apply {
                text = name
                textSize = 12f
                setTextColor(ContextCompat.getColor(context, R.color.dj_text))
                setBackgroundResource(R.drawable.bg_chip)
                setPadding(dp(14), dp(7), dp(14), dp(7))
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { marginEnd = dp(8) }
                setOnClickListener { applyPreset(name) }
            }
            chips.add(chip)
            row.addView(chip)
        }
    }

    private fun buildControls() {
        val container = findViewById<LinearLayout>(R.id.controlContainer)
        controls.forEach { control ->
            val block = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(8), 0, dp(4))
            }
            val header = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val label = TextView(this).apply {
                text = getString(control.labelRes)
                textSize = 14f
                setTextColor(ContextCompat.getColor(context, R.color.dj_text))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val value = TextView(this).apply {
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(ContextCompat.getColor(context, R.color.dj_accent))
            }
            header.addView(label)
            header.addView(value)

            val bar = SeekBar(this).apply {
                max = 100
                progressTintList = ColorStateList.valueOf(
                    ContextCompat.getColor(context, R.color.dj_accent),
                )
                thumbTintList = ColorStateList.valueOf(
                    ContextCompat.getColor(context, R.color.dj_accent_2),
                )
                progressBackgroundTintList = ColorStateList.valueOf(
                    ContextCompat.getColor(context, R.color.dj_panel_2),
                )
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar, progress: Int, fromUser: Boolean) {
                        if (!fromUser) return
                        value.text = progress.toString()
                        settings = control.set(settings, progress).copy(preset = CUSTOM)
                        DjStore.update(settings, persist = false)
                        updateChips()
                    }

                    override fun onStartTrackingTouch(sb: SeekBar) = Unit
                    override fun onStopTrackingTouch(sb: SeekBar) = Unit
                })
            }

            val row = Row(control, bar, value)
            rows.add(row)
            block.addView(header)
            block.addView(bar)
            container.addView(block)
        }
    }

    private fun applyPreset(name: String) {
        settings = DjPresets.create(name, settings.volume)
        DjStore.update(settings, persist = false)
        bindAll()
    }

    private fun bindAll() {
        volumeBar.progress = settings.volume
        volumeValue.text = "${settings.volume}%"
        rows.forEach { row ->
            val value = row.control.get(settings)
            row.bar.progress = value
            row.valueText.text = value.toString()
        }
        updateChips()
    }

    private fun updateChips() {
        chips.forEachIndexed { index, chip ->
            val selected = DjPresets.names[index] == settings.preset
            chip.isSelected = selected
            chip.setTextColor(
                ContextCompat.getColor(
                    this,
                    if (selected) R.color.dj_bg else R.color.dj_text,
                ),
            )
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private class Row(
        val control: Control,
        val bar: SeekBar,
        val valueText: TextView,
    )

    private class Control(
        val labelRes: Int,
        val get: (DjSettings) -> Int,
        val set: (DjSettings, Int) -> DjSettings,
    )

    private companion object {
        const val CUSTOM = "Custom"

        val controls: List<Control> = listOf(
            Control(R.string.dj_control_bass, { it.bass }) { s, v -> s.copy(bass = v) },
            Control(R.string.dj_control_deep_bass, { it.deepBass }) { s, v -> s.copy(deepBass = v) },
            Control(R.string.dj_control_mid, { it.mid }) { s, v -> s.copy(mid = v) },
            Control(R.string.dj_control_treble, { it.treble }) { s, v -> s.copy(treble = v) },
            Control(R.string.dj_control_vocal, { it.vocal }) { s, v -> s.copy(vocal = v) },
            Control(R.string.dj_control_surround, { it.surround }) { s, v -> s.copy(surround = v) },
            Control(R.string.dj_control_stereo, { it.stereo }) { s, v -> s.copy(stereo = v) },
            Control(R.string.dj_control_clarity, { it.clarity }) { s, v -> s.copy(clarity = v) },
            Control(R.string.dj_control_loudness, { it.loudness }) { s, v -> s.copy(loudness = v) },
            Control(R.string.dj_control_dynamic, { it.dynamic }) { s, v -> s.copy(dynamic = v) },
            Control(R.string.dj_control_reverb, { it.reverb }) { s, v -> s.copy(reverb = v) },
            Control(R.string.dj_control_echo, { it.echo }) { s, v -> s.copy(echo = v) },
        )
    }
}
