package com.vddownloader

import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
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
    private val onClose: () -> Unit,
    private val pickFolder: () -> Unit = {}
) {
    private val FOLDER = "folder"

    // Marks the row that uses the drawn globe instead of a text symbol
    private val GLOBE = "globe"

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
        list.addView(row("☾", Lang.t("Dark mode", "ផ្ទៃងងឹត"), Lang.t("Use a dark theme", "ប្រើផ្ទៃពណ៌ងងឹត"), darkSwitch) {
            darkSwitch.toggle()
        })

        list.addView(row("☰", Lang.t("History", "ប្រវត្តិ"), Lang.t("Videos you downloaded", "វីដេអូដែលអ្នកបានទាញយក"), null) {
            History.show(activity)
        })

        val subSwitch = SwitchCompat(activity)
        subSwitch.isChecked = prefs.getBoolean("subtitles", false)
        subSwitch.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("subtitles", checked).apply()
        }
        list.addView(row("CC", Lang.t("Subtitles", "អក្សររត់"), Lang.t("Khmer and English, if available", "ខ្មែរ និងអង់គ្លេស បើមាន"), subSwitch) {
            subSwitch.toggle()
        })

        list.addView(row(FOLDER, Lang.t("Save folder", "ថតរក្សាទុក"), Folder.label(activity), null) {
            AlertDialog.Builder(activity)
                .setTitle(Lang.t("Save folder", "ថតរក្សាទុក"))
                .setMessage(Folder.label(activity))
                .setPositiveButton(Lang.t("Choose folder", "ជ្រើសរើសថត")) { _, _ ->
                    dialog.dismiss()
                    pickFolder()
                }
                .setNeutralButton(Lang.t("Use default", "ប្រើថតដើម")) { _, _ ->
                    Folder.reset(activity)
                    // Reopen so the row shows the new value
                    dialog.dismiss()
                    show()
                }
                .setNegativeButton(Lang.t("Close", "បិទ"), null)
                .show()
        })

        list.addView(row(GLOBE, "English / ខ្មែរ", Lang.t("Tap to change language", "ចុចដើម្បីប្ដូរភាសា"), null) {
            // Changing language redraws the screen, so wait until downloads finish
            if (DownloadService.active) {
                android.widget.Toast.makeText(
                    activity,
                    Lang.t("Wait until the download finishes", "សូមរង់ចាំការទាញយកចប់សិន"),
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            } else {
                prefs.edit().putString("language", if (Lang.khmer) "en" else "km")
                    .putBoolean("reopen_settings", true).apply()
                dialog.dismiss()
                activity.recreate()
            }
        })

        // Keep these last, in this order: Updated engine, Check for update, About.
        // New rows go above this line
        list.addView(row("⚙\uFE0E", Lang.t("Updated engine", "Update ម៉ាស៊ីន"), Lang.t("Refresh yt-dlp", "ធ្វើ yt-dlp ឱ្យថ្មី"), null) {
            updateEngine()
        })

        // The update check lives in AppUpdater; its own button stays off screen
        val hidden = LinearLayout(activity)
        AppUpdater.addButton(activity, hidden)
        val updateRow = row("↓", Lang.t("Check for update", "ពិនិត្យកំណែថ្មី"), Lang.t("Get the newest app version", "យកកំណែ app ថ្មីបំផុត"), null) {
            val button = hidden.getChildAt(0)
            if (button.isEnabled) button.performClick()
        }
        list.addView(updateRow)

        // Purple pill with a yellow version number, shown only when a newer version exists
        val yellow = android.graphics.Color.parseColor("#FFD600")
        val pill = TextView(activity)
        pill.textSize = 18f
        pill.gravity = Gravity.CENTER
        pill.setTextColor(yellow)
        pill.setTypeface(null, android.graphics.Typeface.BOLD)
        pill.setPadding(dp(16), dp(12), dp(16), dp(12))
        val shape = android.graphics.drawable.GradientDrawable()
        shape.setColor(purple)
        shape.cornerRadius = dp(50).toFloat()
        pill.background = shape
        pill.setOnClickListener { updateRow.performClick() }

        // A comfortable width, lined up with the row titles
        val newBox = LinearLayout(activity)
        newBox.setPadding(dp(68), dp(8), dp(24), dp(8))
        newBox.addView(pill, LinearLayout.LayoutParams(dp(180), ViewGroup.LayoutParams.WRAP_CONTENT))
        newBox.visibility = View.GONE
        list.addView(newBox)

        AppUpdater.findNewer(activity) { tag ->
            pill.text = tag
            updateRow.visibility = View.GONE
            newBox.visibility = View.VISIBLE
            // Only the number blinks, the pill stays
            val blink = android.animation.ObjectAnimator.ofArgb(pill, "textColor", yellow, 0x33FFD600)
            blink.duration = 600
            blink.repeatMode = android.animation.ValueAnimator.REVERSE
            blink.repeatCount = android.animation.ValueAnimator.INFINITE
            blink.start()
        }

        list.addView(row("ⓘ", Lang.t("About", "អំពី"), Lang.t("Version $version, share app", "កំណែ $version, ចែករំលែក app"), null) {
            showAbout()
        })

        val scroll = ScrollView(activity)
        scroll.addView(list)

        val heading = SpannableString(Lang.t("Settings", "ការកំណត់"))
        heading.setSpan(ForegroundColorSpan(purple), 0, heading.length, 0)

        dialog = AlertDialog.Builder(activity)
            .setTitle(heading)
            .setView(scroll)
            .setPositiveButton(Lang.t("Close", "បិទ"), null)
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
        if (icon == GLOBE) {
            val globe = globeIcon()
            globe.setBounds(0, 0, dp(22), dp(22))
            symbol.setCompoundDrawables(globe, null, null, null)
        } else if (icon == FOLDER) {
            val folder = folderIcon()
            folder.setBounds(0, 0, dp(22), dp(22))
            symbol.setCompoundDrawables(folder, null, null, null)
        } else {
            symbol.text = icon
        }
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

    // A purple folder, drawn the same way as the globe
    private fun folderIcon() = object : Drawable() {
        private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.8f * density
            strokeJoin = Paint.Join.ROUND
            color = purple
        }

        override fun draw(canvas: Canvas) {
            val w = bounds.width().toFloat()
            val h = bounds.height().toFloat()
            val shape = android.graphics.Path()
            shape.moveTo(w * 0.08f, h * 0.18f)
            shape.lineTo(w * 0.40f, h * 0.18f)
            shape.lineTo(w * 0.52f, h * 0.32f)
            shape.lineTo(w * 0.92f, h * 0.32f)
            shape.lineTo(w * 0.92f, h * 0.82f)
            shape.lineTo(w * 0.08f, h * 0.82f)
            shape.close()
            canvas.drawPath(shape, pen)
        }

        override fun setAlpha(alpha: Int) {
            pen.alpha = alpha
        }

        override fun setColorFilter(filter: ColorFilter?) {
            pen.colorFilter = filter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    // A purple globe drawn in code, so no extra image file is needed
    private fun globeIcon() = object : Drawable() {
        private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.8f * density
            color = purple
        }

        override fun draw(canvas: Canvas) {
            val x = bounds.exactCenterX()
            val y = bounds.exactCenterY()
            val r = bounds.width() / 2f - pen.strokeWidth
            canvas.drawCircle(x, y, r, pen)
            canvas.drawOval(RectF(x - r * 0.45f, y - r, x + r * 0.45f, y + r), pen)
            canvas.drawLine(x - r, y, x + r, y, pen)
        }

        override fun setAlpha(alpha: Int) {
            pen.alpha = alpha
        }

        override fun setColorFilter(filter: ColorFilter?) {
            pen.colorFilter = filter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    private fun showAbout() {
        AlertDialog.Builder(activity)
            .setTitle("VD Downloader")
            .setMessage(
                Lang.t("Version", "កំណែ") + " $version\n\n" +
                    Lang.t(
                        "Download only videos you own or have permission to save.",
                        "ទាញយកតែវីដេអូដែលជារបស់អ្នក ឬអ្នកមានការអនុញ្ញាត។"
                    )
            )
            .setPositiveButton(Lang.t("Share app", "ចែករំលែក app")) { _, _ ->
                val send = Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(
                        Intent.EXTRA_TEXT,
                        "https://github.com/yuthdimong-crypto/VDDownloader/releases/latest"
                    )
                activity.startActivity(Intent.createChooser(send, "Share app"))
            }
            .setNegativeButton(Lang.t("Close", "បិទ"), null)
            .show()
    }
}
