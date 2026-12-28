package com.vddownloader

import android.content.Intent
import android.content.SharedPreferences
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

// The Settings dialog: one row per option, each with an icon and a short description
class SettingsScreen(
    private val activity: AppCompatActivity,
    private val prefs: SharedPreferences,
    private val updateEngine: () -> Unit,
    private val onClose: () -> Unit
) {
    private val density = activity.resources.displayMetrics.density
    private fun dp(value: Int) = (value * density).toInt()

    private val version: String =
        activity.packageManager.getPackageInfo(activity.packageName, 0).versionName ?: ""

    fun show() {
        val list = LinearLayout(activity)
        list.orientation = LinearLayout.VERTICAL
        list.setPadding(0, dp(8), 0, 0)

        val darkSwitch = SwitchCompat(activity)
        darkSwitch.isChecked = prefs.getBoolean("dark", false)
        darkSwitch.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("dark", checked).apply()
        }
        list.addView(row("🌙", "Dark mode", "Use a dark theme", darkSwitch) {
            darkSwitch.toggle()
        })

        // The update check lives in AppUpdater; its own button stays off screen
        val hidden = LinearLayout(activity)
        AppUpdater.addButton(activity, hidden)
        list.addView(row("⬇️", "Check for update", "Get the newest app version", null) {
            val button = hidden.getChildAt(0)
            if (button.isEnabled) button.performClick()
        })

        list.addView(row("⚙️", "Updated engine", "Refresh yt-dlp", null) {
            updateEngine()
        })

        list.addView(row("ℹ️", "About", "Version $version, share app", null) {
            showAbout()
        })

        val scroll = ScrollView(activity)
        scroll.addView(list)

        val dialog = AlertDialog.Builder(activity)
            .setTitle("Settings")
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
        symbol.textSize = 20f
        line.addView(symbol, LinearLayout.LayoutParams(dp(44), ViewGroup.LayoutParams.WRAP_CONTENT))

        val texts = LinearLayout(activity)
        texts.orientation = LinearLayout.VERTICAL

        val name = TextView(activity)
        name.text = title
        name.textSize = 16f
        texts.addView(name)

        val info = TextView(activity)
        info.text = subtitle
        info.textSize = 12f
        info.alpha = 0.6f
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
