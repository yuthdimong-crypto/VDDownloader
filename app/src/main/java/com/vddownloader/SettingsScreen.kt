package com.vddownloader

import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat

// The Settings page ("More"): one glass card per option
class SettingsScreen(
    private val activity: AppCompatActivity,
    private val prefs: SharedPreferences,
    private val updateEngine: () -> Unit,
    private val onClose: () -> Unit,
    private val pickFolder: () -> Unit = {}
) {
    // Which symbol each row shows
    private val MOON = 0
    private val CLOCK = 1
    private val CC = 2
    private val FOLDER = 3
    private val GLOBE = 4
    private val GEAR = 5
    private val UPDATE = 6
    private val INFO = 7

    private val density = activity.resources.displayMetrics.density
    private fun dp(value: Int) = (value * density).toInt()
    private val purple = ContextCompat.getColor(activity, R.color.accent)

    private val version: String =
        activity.packageManager.getPackageInfo(activity.packageName, 0).versionName ?: ""

    fun show() {
        val dark = (activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val navy = ContextCompat.getColor(activity, R.color.text_dark)
        val dialog = AppCompatDialog(activity, R.style.Theme_VDDownloader)

        val list = LinearLayout(activity)
        list.orientation = LinearLayout.VERTICAL
        list.setPadding(dp(14), dp(12), dp(14), dp(12))

        // Back arrow, "More" and the Settings chip
        val top = LinearLayout(activity)
        top.gravity = Gravity.CENTER_VERTICAL
        top.setPadding(0, 0, 0, dp(8))
        val back = TextView(activity)
        back.text = "←"
        back.textSize = 26f
        back.setTextColor(purple)
        back.setPadding(dp(4), 0, dp(16), 0)
        back.setOnClickListener { dialog.dismiss() }
        top.addView(back)
        val heading = TextView(activity)
        heading.text = Lang.t("More", "បន្ថែម")
        heading.textSize = 24f
        heading.setTypeface(null, Typeface.BOLD)
        heading.setTextColor(navy)
        top.addView(heading, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val chip = TextView(activity)
        chip.text = Lang.t("⚙\uFE0E Settings", "⚙\uFE0E ការកំណត់")
        chip.textSize = 14f
        chip.setTypeface(null, Typeface.BOLD)
        chip.setTextColor(purple)
        chip.setPadding(dp(16), dp(10), dp(16), dp(10))
        chip.background = GlassUi.glass(activity, 22, dark)
        top.addView(chip)
        list.addView(top)

        fun add(view: View) {
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.topMargin = dp(8)
            list.addView(view, lp)
        }

        val darkSwitch = SwitchCompat(activity)
        darkSwitch.isChecked = prefs.getBoolean("dark", false)
        darkSwitch.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("dark", checked)
                .putBoolean("reopen_settings", true).apply()
            dialog.dismiss()
        }
        add(row(dark, MOON, Lang.t("Dark mode", "ផ្ទៃងងឹត"), Lang.t("Use a dark theme", "ប្រើផ្ទៃពណ៌ងងឹត"), darkSwitch) {
            darkSwitch.toggle()
        })

        add(row(dark, CLOCK, Lang.t("History", "ប្រវត្តិ"), Lang.t("Videos you downloaded", "វីដេអូដែលអ្នកបានទាញយក"), null) {
            History.show(activity)
        })

        val subSwitch = SwitchCompat(activity)
        subSwitch.isChecked = prefs.getBoolean("subtitles", false)
        subSwitch.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("subtitles", checked).apply()
        }
        add(row(dark, CC, Lang.t("Subtitles", "អក្សររត់"), Lang.t("Khmer and English, if available", "ខ្មែរ និងអង់គ្លេស បើមាន"), subSwitch) {
            subSwitch.toggle()
        })

        add(row(dark, FOLDER, Lang.t("Save folder", "ថតរក្សាទុក"), Folder.label(activity), null) {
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

        add(row(dark, GLOBE, "English / ខ្មែរ", Lang.t("Tap to change language", "ចុចដើម្បីប្ដូរភាសា"), null) {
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
        add(row(dark, GEAR, Lang.t("Updated engine", "Update ម៉ាស៊ីន"), Lang.t("Refresh yt-dlp", "ធ្វើ yt-dlp ឱ្យថ្មី"), null) {
            updateEngine()
        })

        // The update check lives in AppUpdater; its own button stays off screen
        val hidden = LinearLayout(activity)
        AppUpdater.addButton(activity, hidden)
        val updateRow = row(dark, UPDATE, Lang.t("Check for update", "ពិនិត្យកំណែថ្មី"), Lang.t("Get the newest app version", "យកកំណែ app ថ្មីបំផុត"), null) {
            val button = hidden.getChildAt(0)
            if (button.isEnabled) button.performClick()
        }
        add(updateRow)

        AppUpdater.findNewer(activity) { tag ->
            // Purple pill with a yellow version number takes the place of the row text
            val yellow = Color.parseColor("#FFD600")
            val pill = TextView(activity)
            pill.text = tag
            pill.textSize = 18f
            pill.gravity = Gravity.CENTER
            pill.setTextColor(yellow)
            pill.setTypeface(null, Typeface.BOLD)
            pill.setPadding(dp(16), dp(10), dp(16), dp(10))
            val shape = GradientDrawable()
            shape.setColor(purple)
            shape.cornerRadius = dp(50).toFloat()
            pill.background = shape
            pill.setOnClickListener { updateRow.performClick() }

            val line = updateRow as LinearLayout
            line.removeViews(1, line.childCount - 1)
            line.addView(pill, LinearLayout.LayoutParams(dp(180), ViewGroup.LayoutParams.WRAP_CONTENT))

            // Only the number blinks, the pill stays
            val blink = android.animation.ObjectAnimator.ofArgb(pill, "textColor", yellow, 0x33FFD600)
            blink.duration = 600
            blink.repeatMode = android.animation.ValueAnimator.REVERSE
            blink.repeatCount = android.animation.ValueAnimator.INFINITE
            blink.start()
        }

        add(row(dark, INFO, Lang.t("About", "អំពី"), Lang.t("Version $version, share app", "កំណែ $version, ចែករំលែក app"), null) {
            showAbout()
        })

        val close = TextView(activity)
        close.text = Lang.t("CLOSE", "បិទ")
        close.textSize = 15f
        close.gravity = Gravity.CENTER
        close.setTypeface(null, Typeface.BOLD)
        close.setTextColor(Color.WHITE)
        close.background = ContextCompat.getDrawable(activity, R.drawable.bg_gradient)
        close.setPadding(0, dp(13), 0, dp(13))
        close.setOnClickListener { dialog.dismiss() }
        add(close)

        val scroll = ScrollView(activity)
        scroll.addView(list)

        val page = LinearLayout(activity)
        page.orientation = LinearLayout.VERTICAL
        page.gravity = Gravity.CENTER_HORIZONTAL
        val screen = activity.resources.displayMetrics.widthPixels
        val width = if (screen > dp(600)) dp(600) else LinearLayout.LayoutParams.MATCH_PARENT
        page.addView(scroll, LinearLayout.LayoutParams(width, 0, 1f))

        val bar = GlassUi.bottomBar(activity, dark, 3, listOf(
            { dialog.dismiss() },
            { dialog.dismiss(); GlassUi.showDownloads(activity) },
            { History.show(activity) },
            { }
        ))
        val barParams = LinearLayout.LayoutParams(width, dp(68))
        barParams.setMargins(dp(12), dp(4), dp(12), dp(10))
        page.addView(bar, barParams)

        page.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            if (dark) intArrayOf(Color.parseColor("#0F111A"), Color.parseColor("#171B36"), Color.parseColor("#1B1530"))
            else intArrayOf(Color.parseColor("#E9EEFF"), Color.parseColor("#D6E4FF"), Color.parseColor("#EFE6FF"))
        )

        dialog.supportRequestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(page, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        dialog.window?.let { window ->
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            window.statusBarColor = Color.parseColor(if (dark) "#0F111A" else "#E9EEFF")
            window.navigationBarColor = Color.parseColor(if (dark) "#1B1530" else "#EFE6FF")
        }
        dialog.setOnDismissListener { onClose() }
        dialog.show()
    }

    // One glass card: coloured icon, title, small text, and a switch or an arrow
    private fun row(
        dark: Boolean,
        icon: Int,
        title: String,
        subtitle: String,
        end: View?,
        onTap: () -> Unit
    ): View {
        val line = LinearLayout(activity)
        line.orientation = LinearLayout.HORIZONTAL
        line.gravity = Gravity.CENTER_VERTICAL
        line.setPadding(dp(14), dp(10), dp(14), dp(10))
        line.minimumHeight = dp(70)
        line.background = GlassUi.glass(activity, 20, dark)

        val ripple = TypedValue()
        activity.theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)
        line.foreground = ContextCompat.getDrawable(activity, ripple.resourceId)
        line.setOnClickListener { onTap() }

        val symbol = View(activity)
        symbol.background = RowIcon(icon)
        val symbolParams = LinearLayout.LayoutParams(dp(46), dp(46))
        symbolParams.rightMargin = dp(14)
        line.addView(symbol, symbolParams)

        val texts = LinearLayout(activity)
        texts.orientation = LinearLayout.VERTICAL

        val name = TextView(activity)
        name.text = title
        name.textSize = 16f
        name.setTypeface(null, Typeface.BOLD)
        name.setTextColor(ContextCompat.getColor(activity, R.color.text_dark))
        texts.addView(name)

        val info = TextView(activity)
        info.text = subtitle
        info.textSize = 12f
        info.setTextColor(Color.parseColor(if (dark) "#B6BEDD" else "#4B639E"))
        texts.addView(info)

        line.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (end != null) {
            line.addView(end)
        } else {
            val arrow = TextView(activity)
            arrow.text = "›"
            arrow.textSize = 24f
            arrow.setTextColor(purple)
            line.addView(arrow)
        }
        return line
    }

    // A rounded colour square with a white symbol, drawn on a 44 x 44 grid
    private inner class RowIcon(private val kind: Int) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun draw(canvas: Canvas) {
            val colours = when (kind) {
                MOON, GEAR -> "#9A6BFF" to "#5B3DF0"
                CLOCK -> "#33BBFF" to "#0B7CFF"
                CC -> "#FF5CC0" to "#FF2E93"
                FOLDER, INFO -> "#FFC83D" to "#FF9500"
                GLOBE -> "#35E095" to "#0FBF6A"
                else -> "#2EE0D0" to "#08B8C8"
            }
            canvas.save()
            canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
            canvas.scale(bounds.width() / 44f, bounds.height() / 44f)

            paint.style = Paint.Style.FILL
            paint.shader = LinearGradient(0f, 0f, 44f, 44f,
                Color.parseColor(colours.first), Color.parseColor(colours.second), Shader.TileMode.CLAMP)
            canvas.drawRoundRect(RectF(0f, 0f, 44f, 44f), 13f, 13f, paint)
            paint.shader = null
            GlassUi.iconShine(canvas)

            paint.color = Color.WHITE
            paint.strokeWidth = 2.6f
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeJoin = Paint.Join.ROUND
            val path = Path()
            when (kind) {
                MOON -> {
                    path.addCircle(21f, 23f, 10f, Path.Direction.CW)
                    val cut = Path()
                    cut.addCircle(27f, 17f, 9f, Path.Direction.CW)
                    path.op(cut, Path.Op.DIFFERENCE)
                    canvas.drawPath(path, paint)
                }
                CLOCK -> {
                    canvas.drawCircle(22f, 22f, 11f, paint)
                    paint.color = Color.parseColor(colours.second)
                    canvas.drawLine(22f, 16f, 22f, 22f, paint)
                    canvas.drawLine(22f, 22f, 27f, 24f, paint)
                }
                CC -> {
                    paint.typeface = Typeface.DEFAULT_BOLD
                    paint.textAlign = Paint.Align.CENTER
                    paint.textSize = 18f
                    canvas.drawText("CC", 22f, 28.5f, paint)
                }
                FOLDER -> {
                    path.moveTo(11f, 13f)
                    path.lineTo(19f, 13f)
                    path.lineTo(22f, 16f)
                    path.lineTo(33f, 16f)
                    path.lineTo(33f, 31f)
                    path.lineTo(11f, 31f)
                    path.close()
                    canvas.drawPath(path, paint)
                }
                GLOBE -> {
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 2f
                    canvas.drawCircle(22f, 22f, 11f, paint)
                    canvas.drawOval(RectF(17f, 11f, 27f, 33f), paint)
                    canvas.drawLine(11f, 22f, 33f, 22f, paint)
                }
                GEAR -> {
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 4.4f
                    canvas.drawCircle(22f, 22f, 6.5f, paint)
                    paint.strokeWidth = 3.6f
                    for (step in 0 until 8) {
                        canvas.save()
                        canvas.rotate(step * 45f, 22f, 22f)
                        canvas.drawLine(22f, 11f, 22f, 13.5f, paint)
                        canvas.restore()
                    }
                }
                UPDATE -> {
                    paint.style = Paint.Style.STROKE
                    canvas.drawLine(22f, 11f, 22f, 25f, paint)
                    path.moveTo(16f, 20f)
                    path.lineTo(22f, 26f)
                    path.lineTo(28f, 20f)
                    canvas.drawPath(path, paint)
                    canvas.drawLine(13f, 32f, 31f, 32f, paint)
                }
                else -> {
                    // Letter i in a circle
                    canvas.drawCircle(22f, 22f, 11f, paint)
                    paint.color = Color.parseColor(colours.second)
                    paint.strokeWidth = 3f
                    canvas.drawPoint(22f, 16.5f, paint)
                    canvas.drawLine(22f, 21.5f, 22f, 28f, paint)
                }
            }
            canvas.restore()
        }

        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(filter: ColorFilter?) {}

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
