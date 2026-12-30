package com.vddownloader

import android.content.Intent
import android.content.SharedPreferences
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat

// The Settings dialog: one row per option, with purple text and icons
class SettingsScreen(
    private val activity: AppCompatActivity,
    private val prefs: SharedPreferences,
    private val updateEngine: () -> Unit,
    private val onClose: () -> Unit
) {
    private val density = activity.resources.displayMetrics.density
    private fun dp(value: Int) = (value * density).toInt()
    private val purple = ContextCompat.getColor(activity, R.color.accent)

    private val version: String =
        activity.packageManager.getPackageInfo(activity.packageName, 0).versionName ?: ""

    fun show() {
        val list = LinearLayout(activity)
        list.orientation = LinearLayout.VERTICAL
        list.setPadding(0, dp(8), 0, 0)

        lateinit var dialog: AlertDialog
        val darkSwitch = SwitchCompat(activity)
        darkSwitch.isChecked = prefs.getBoolean("dark", false)
        darkSwitch.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("dark", checked)
                .putBoolean("reopen_settings", true).apply()
            dialog.dismiss()
        }
        // \uFE0E asks for the plain symbol, which can take a color
        list.addView(row("☾", "Dark mode", "Use a dark theme", darkSwitch) {
            darkSwitch.toggle()
        })

        list.addView(row("⚙\uFE0E", "Updated engine", "Refresh yt-dlp", null) {
            updateEngine()
        })

        // The update check lives in AppUpdater; its own button stays off screen
        val hidden = LinearLayout(activity)
        AppUpdater.addButton(activity, hidden)
        val updateRow = row("↓", "Check for update", "Get the newest app version", null) {
            val button = hidden.getChildAt(0)
            if (button.isEnabled) button.performClick()
        }
        list.addView(updateRow)

        // Takes the row's place only while a newer version exists
        val pill = TextView(activity)
        pill.textSize = 18f
        pill.gravity = Gravity.CENTER
        pill.setTextColor(android.graphics.Color.WHITE)
        pill.setTypeface(null, android.graphics.Typeface.BOLD)
        pill.setPadding(dp(16), dp(12), dp(16), dp(12))
        val shape = android.graphics.drawable.GradientDrawable()
        shape.setColor(purple)
        shape.cornerRadius = dp(50).toFloat()
        pill.background = shape
        pill.setOnClickListener { updateRow.performClick() }

        val caption = TextView(activity)
        caption.text = "New version Available"
        caption.textSize = 12f
        caption.gravity = Gravity.CENTER
        caption.setPadding(0, dp(4), 0, 0)
        caption.setTypeface(null, android.graphics.Typeface.BOLD)
        caption.setTextColor(android.graphics.Color.parseColor("#F5B800"))

        // The pill is as wide as the words "Updated engine"
        pill.textSize = 16f
        val probe = TextView(activity)
        probe.textSize = 16f
        val pillWidth = probe.paint.measureText("Updated engine").toInt()

        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        val newBox = LinearLayout(activity)
        newBox.orientation = LinearLayout.VERTICAL
        newBox.gravity = Gravity.CENTER_HORIZONTAL
        newBox.setPadding(0, dp(8), 0, dp(8))
        newBox.addView(pill, LinearLayout.LayoutParams(pillWidth, wrap))
        newBox.addView(caption, LinearLayout.LayoutParams(wrap, wrap))
        newBox.visibility = View.GONE
        val place = LinearLayout.LayoutParams(wrap, wrap)
        place.leftMargin = dp(68)
        list.addView(newBox, place)

        AppUpdater.findNewer(activity) { tag ->
            pill.text = tag
            updateRow.visibility = View.GONE
            newBox.visibility = View.VISIBLE
            val blink = android.view.animation.AlphaAnimation(1f, 0.2f)
            blink.duration = 600
            blink.repeatMode = android.view.animation.Animation.REVERSE
            blink.repeatCount = android.view.animation.Animation.INFINITE
            caption.startAnimation(blink)
        }

        list.addView(row("ⓘ", "About", "Version $version, share app", null) {
            showAbout()
        })

        val scroll = ScrollView(activity)
        scroll.addView(list)

        val heading = SpannableString("Settings")
        heading.setSpan(ForegroundColorSpan(purple), 0, heading.length, 0)

        dialog = AlertDialog.Builder(activity)
            .setTitle(heading)
            .setView(scroll)
            .setPositiveButton("Close", null)
            .create()
        dialog.setOnDismissListener { onClose() }
        dialog.show()
    }

    private fun row(
        icon: String,
        title: String,
        subtitle: String,
        end: View?,
        onTap: () -> Unit
    ): View {
        val line = LinearLayout(activity)
        line.orientation = LinearLayout.HORIZONTAL
        line.gravity = Gravity.CENTER_VERTICAL
        line.setPadding(dp(24), dp(12), dp(24), dp(12))

        val ripple = TypedValue()
        activity.theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)
        line.setBackgroundResource(ripple.resourceId)
        line.setOnClickListener { onTap() }

        val symbol = TextView(activity)
        symbol.text = icon
        symbol.textSize = 22f
        symbol.setTextColor(purple)
        symbol.paint.isFakeBoldText = true
        line.addView(symbol, LinearLayout.LayoutParams(dp(44), ViewGroup.LayoutParams.WRAP_CONTENT))

        val texts = LinearLayout(activity)
        texts.orientation = LinearLayout.VERTICAL

        val name = TextView(activity)
        name.text = title
        name.textSize = 16f
        name.setTextColor(purple)
        texts.addView(name)

        val info = TextView(activity)
        info.text = subtitle
        info.textSize = 12f
        info.setTextColor(purple)
        info.alpha = 0.7f
        texts.addView(info)

        line.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (end != null) line.addView(end)
        return line
    }

    private fun showAbout() {
        AlertDialog.Builder(activity)
            .setTitle("VD Downloader")
            .setMessage(
                "Version $version\n\n" +
                    "Download only videos you own or have permission to save."
            )
            .setPositiveButton("Share app") { _, _ ->
                val send = Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(
                        Intent.EXTRA_TEXT,
                        "https://github.com/yuthdimong-crypto/VDDownloader/releases/latest"
                    )
                activity.startActivity(Intent.createChooser(send, "Share app"))
            }
            .setNegativeButton("Close", null)
            .show()
    }
}
