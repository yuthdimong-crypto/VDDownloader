package com.vddownloader

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

// Draws the four coloured quality cards and the Auto chip
object QualityCards {

    private class Style(val mode: String, val title: String, val top: String, val bottom: String)

    private val styles = listOf(
        Style("2160", "4K", "#FF5CC0", "#FF2E93"),
        Style("1080", "1080p", "#33BBFF", "#0B7CFF"),
        Style("720", "720p", "#35E095", "#0FBF6A"),
        Style("mp3", "MP3", "#FFC83D", "#FF9500")
    )

    private const val HEADER_TAG = "quality_header"

    // buttons must be in the order 4K, 1080p, 720p, MP3
    fun show(activity: AppCompatActivity, buttons: List<Button>, mode: String, onAuto: () -> Unit) {
        val density = activity.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val accent = ContextCompat.getColor(activity, R.color.accent)
        val dark = ContextCompat.getColor(activity, R.color.text_dark)
        val grey = ContextCompat.getColor(activity, R.color.text_secondary)

        val isNight = (activity.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES

        for ((index, button) in buttons.withIndex()) {
            val style = styles[index]
            val selected = style.mode == mode
            val colour = Color.parseColor(style.bottom)

            button.background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                // A light wash of the card colour works in both light and dark mode
                setColor(Color.argb(if (selected) 80 else 36, Color.red(colour), Color.green(colour), Color.blue(colour)))
                // Selected: purple edge. Others: bright glass edge
                if (selected) setStroke(dp(2), accent) else setStroke(dp(1), GlassUi.edge(isNight))
            }
            button.backgroundTintList = null
            button.stateListAnimator = null

            val second = if (style.mode == "mp3") Lang.t("Audio", "សំឡេង") else Lang.t("Download", "ទាញយក")
            val text = SpannableString("${style.title}\n$second")
            val end = style.title.length
            text.setSpan(StyleSpan(Typeface.BOLD), 0, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            text.setSpan(RelativeSizeSpan(1.35f), 0, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            text.setSpan(ForegroundColorSpan(grey), end, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            button.text = text
            button.setTextColor(dark)
            button.textSize = 11f
            button.gravity = Gravity.CENTER
            button.setPadding(dp(2), dp(12), dp(2), dp(8))
            button.setCompoundDrawables(null, icon(activity, style), null, null)
            button.compoundDrawablePadding = dp(8)

            val lp = button.layoutParams
            lp.height = dp(122)
            button.layoutParams = lp
        }

        showAutoChip(activity, buttons[0], mode == "auto", onAuto)
    }

    // Puts the "Auto" chip on the right of the "Select Quality" title
    private fun showAutoChip(activity: AppCompatActivity, first: Button, active: Boolean, onAuto: () -> Unit) {
        val density = activity.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val accent = ContextCompat.getColor(activity, R.color.accent)

        val card = first.parent.parent as? LinearLayout ?: return
        var header = card.findViewWithTag<LinearLayout>(HEADER_TAG)
        if (header == null) {
            val title = card.getChildAt(0) as? TextView ?: return
            card.removeViewAt(0)
            header = LinearLayout(activity)
            header.tag = HEADER_TAG
            header.orientation = LinearLayout.HORIZONTAL
            header.gravity = Gravity.CENTER_VERTICAL
            header.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val chip = TextView(activity)
            chip.text = "⚡ Auto"
            chip.textSize = 13f
            chip.setTypeface(null, Typeface.BOLD)
            chip.setPadding(dp(14), dp(6), dp(14), dp(6))
            header.addView(chip)
            card.addView(header, 0, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        val chip = header.getChildAt(1) as TextView
        chip.background = GradientDrawable().apply {
            cornerRadius = dp(20).toFloat()
            // Glass chip: a light purple wash when Auto is on
            setColor(if (active) Color.argb(40, Color.red(accent), Color.green(accent), Color.blue(accent)) else Color.TRANSPARENT)
            setStroke(dp(1), if (active) accent else Color.argb(90, Color.red(accent), Color.green(accent), Color.blue(accent)))
        }
        chip.setTextColor(accent)
        chip.setOnClickListener { onAuto() }
    }

    // A rounded colour square with a white symbol on it
    private fun icon(activity: AppCompatActivity, style: Style): Drawable {
        val size = (44 * activity.resources.displayMetrics.density).toInt()
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        // All drawing below uses a 44 x 44 grid
        canvas.scale(size / 44f, size / 44f)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, 44f, 44f,
            Color.parseColor(style.top), Color.parseColor(style.bottom), Shader.TileMode.CLAMP)
        canvas.drawRoundRect(RectF(0f, 0f, 44f, 44f), 12f, 12f, paint)
        paint.shader = null
        GlassUi.iconShine(canvas)
        paint.color = Color.WHITE

        when (style.mode) {
            "2160" -> {
                // Video camera
                canvas.drawRoundRect(RectF(9f, 14f, 28f, 30f), 4f, 4f, paint)
                val lens = Path()
                lens.moveTo(29f, 20f)
                lens.lineTo(36f, 15f)
                lens.lineTo(36f, 29f)
                lens.lineTo(29f, 24f)
                lens.close()
                canvas.drawPath(lens, paint)
            }
            "1080" -> {
                paint.typeface = Typeface.DEFAULT_BOLD
                paint.textAlign = Paint.Align.CENTER
                paint.textSize = 19f
                canvas.drawText("HD", 22f, 29f, paint)
            }
            "720" -> {
                // Play triangle
                val play = Path()
                play.moveTo(16f, 12f)
                play.lineTo(33f, 22f)
                play.lineTo(16f, 32f)
                play.close()
                canvas.drawPath(play, paint)
            }
            else -> {
                // Music note
                canvas.drawOval(RectF(11f, 27f, 20f, 34f), paint)
                canvas.drawOval(RectF(25f, 24f, 34f, 31f), paint)
                canvas.drawRect(17.5f, 13f, 20f, 31f, paint)
                canvas.drawRect(31.5f, 10f, 34f, 28f, paint)
                val beam = Path()
                beam.moveTo(17.5f, 13f)
                beam.lineTo(34f, 10f)
                beam.lineTo(34f, 15f)
                beam.lineTo(17.5f, 18f)
                beam.close()
                canvas.drawPath(beam, paint)
            }
        }

        val drawable = BitmapDrawable(activity.resources, bitmap)
        drawable.setBounds(0, 0, size, size)
        return drawable
    }
}
