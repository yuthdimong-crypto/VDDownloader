package com.vddownloader

import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

// Gives the home screen the bright "crystal glass" look:
// soft gradient background, see-through cards, platform chips and a bottom bar
object GlassUi {

    private class Platform(val file: String, val letter: String, val name: String, val top: String, val bottom: String)

    private val platforms = listOf(
        Platform("logo_tiktok", "T", "TikTok", "#3A3A46", "#0B0B10"),
        Platform("logo_instagram", "I", "Instagram", "#A445E8", "#FF5A7A"),
        Platform("logo_x", "X", "X (Twitter)", "#3A3A46", "#0B0B10"),
        Platform("logo_youtube", "Y", "YouTube", "#FF5560", "#E8101F"),
        Platform("logo_facebook", "F", "Facebook", "#3AAEFF", "#1369F0"),
        Platform("logo_pinterest", "P", "Pinterest", "#FF4B5C", "#D7001D")
    )

    private const val ALL_PLATFORMS =
        "TikTok, Instagram, X (Twitter), Facebook, YouTube, Vimeo, Pinterest, rednote, Bilibili, Weibo"

    fun apply(
        activity: AppCompatActivity,
        input: EditText,
        downloadBtn: Button,
        pasteBtn: Button,
        parallelBtn: Button,
        settingsBtn: Button,
        firstQuality: Button,
        onSettings: () -> Unit
    ) {
        val density = activity.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val dark = isDark(activity)

        val root = activity.findViewById<ViewGroup>(android.R.id.content)
        val scroll = root.getChildAt(0) as? ScrollView ?: return
        val content = scroll.getChildAt(0) as? LinearLayout ?: return

        // Background and system bars
        scroll.background = Backdrop(dark)
        activity.window.statusBarColor = Color.parseColor(if (dark) "#0F111A" else "#E9EEFF")
        activity.window.navigationBarColor = Color.parseColor(if (dark) "#1B1530" else "#EFE6FF")

        // The settings button moves to the bottom bar
        settingsBtn.visibility = View.GONE

        styleHeader(activity, content, dark)

        val pill = input.parent as? LinearLayout
        if (pill != null) {
            pill.background = glass(activity, 32, dark)
            val link = pill.getChildAt(0)
            if (link !== input) {
                // A small glass square behind the link symbol
                val symbol = ContextCompat.getDrawable(activity, R.drawable.ic_link)
                if (symbol != null) {
                    link.background = LayerDrawable(arrayOf(
                        glass(activity, 14, dark),
                        InsetDrawable(symbol, dp(10), dp(10), dp(10), dp(10))
                    ))
                    val lp = link.layoutParams
                    lp.width = dp(48)
                    lp.height = dp(48)
                    link.layoutParams = lp
                }
            }
            pill.setPadding(dp(10), dp(10), dp(10), dp(10))
            // The preview card sits right under the link box
            val next = content.getChildAt(content.indexOfChild(pill) + 1)
            if (next is LinearLayout) next.background = glass(activity, 20, dark)
        }

        downloadBtn.foreground = gloss(activity)
        pasteBtn.foreground = gloss(activity)
        parallelBtn.background = glass(activity, 28, dark)

        val qualityCard = firstQuality.parent.parent as? LinearLayout
        if (qualityCard != null) {
            qualityCard.background = glass(activity, 22, dark)
            val platformCard = content.getChildAt(content.indexOfChild(qualityCard) + 1) as? LinearLayout
            if (platformCard != null) buildPlatforms(activity, platformCard, dark)
        }

        addBottomBar(activity, root, scroll, content, dark, onSettings)
    }

    private fun isDark(activity: AppCompatActivity): Boolean =
        (activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    // A see-through card with a bright edge, like glass
    fun glass(activity: AppCompatActivity, radius: Int, dark: Boolean): Drawable {
        val density = activity.resources.displayMetrics.density
        val corner = radius * density
        val fill = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            if (dark) intArrayOf(Color.parseColor("#33FFFFFF"), Color.parseColor("#14FFFFFF"), Color.parseColor("#1FB7A6FF"))
            else intArrayOf(Color.parseColor("#E6FFFFFF"), Color.parseColor("#8CFFFFFF"), Color.parseColor("#B3F3EEFF"))
        )
        fill.cornerRadius = corner
        fill.setStroke((1.5f * density).toInt(), Color.parseColor(if (dark) "#40FFFFFF" else "#FFFFFFFF"))

        // A faint blue ring outside the bright edge, so the card stands out
        val ring = GradientDrawable()
        ring.cornerRadius = corner + density
        ring.setStroke(density.toInt().coerceAtLeast(1), Color.parseColor(if (dark) "#22000000" else "#2E7C8CFF"))

        val layers = LayerDrawable(arrayOf(ring, fill))
        val inset = density.toInt().coerceAtLeast(1)
        layers.setLayerInset(1, inset, inset, inset, inset)
        return layers
    }

    // The shine drawn over the coloured buttons
    private fun gloss(activity: AppCompatActivity): Drawable {
        val density = activity.resources.displayMetrics.density
        val shine = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.parseColor("#59FFFFFF"), Color.parseColor("#00FFFFFF"), Color.parseColor("#1F8FE3FF"))
        )
        shine.cornerRadius = 50 * density
        shine.setStroke((1.5f * density).toInt(), Color.parseColor("#99FFFFFF"))
        return shine
    }

    // Rounds the logo corners (the icon file is not changed) and colours the subtitle
    private fun styleHeader(activity: AppCompatActivity, content: LinearLayout, dark: Boolean) {
        val soft = Color.parseColor(if (dark) "#B6BEDD" else "#4B639E")
        for (i in 0 until content.childCount) {
            val child = content.getChildAt(i)
            if (child is LinearLayout && child.childCount == 2) {
                val logo = child.getChildAt(0)
                val texts = child.getChildAt(1)
                if (logo.javaClass == View::class.java && texts is LinearLayout) {
                    logo.foreground = null
                    logo.outlineProvider = object : ViewOutlineProvider() {
                        override fun getOutline(view: View, outline: Outline) {
                            val w = view.width / 1254f
                            val h = view.height / 1254f
                            outline.setRoundRect(
                                (58 * w).toInt(), (54 * h).toInt(),
                                (1193 * w).toInt(), (1194 * h).toInt(), 270 * w
                            )
                        }
                    }
                    logo.clipToOutline = true
                    (texts.getChildAt(1) as? TextView)?.setTextColor(soft)

                    // The description card is right under the header
                    val description = content.getChildAt(i + 1) as? TextView
                    if (description != null) {
                        val density = activity.resources.displayMetrics.density
                        val pad = (14 * density).toInt()
                        description.background = glass(activity, 20, dark)
                        description.setPadding(pad, pad, pad, pad)
                        description.setTextColor(soft)
                    }
                    return
                }
            }
        }
    }

    // Replaces the long platform text with a row of coloured chips
    private fun buildPlatforms(activity: AppCompatActivity, card: LinearLayout, dark: Boolean) {
        val density = activity.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val accent = ContextCompat.getColor(activity, R.color.accent)
        val soft = Color.parseColor(if (dark) "#B6BEDD" else "#4B639E")

        card.background = glass(activity, 22, dark)
        card.setPadding(dp(10), dp(14), dp(10), dp(12))

        val title = card.getChildAt(0) as? TextView ?: return
        card.removeAllViews()

        val showAll = {
            AlertDialog.Builder(activity)
                .setTitle(title.text)
                .setItems((ALL_PLATFORMS.split(", ") + Lang.t("and more", "និងច្រើនទៀត")).toTypedArray(), null)
                .setPositiveButton(Lang.t("Close", "បិទ"), null)
                .show()
            Unit
        }

        val header = LinearLayout(activity)
        header.gravity = Gravity.CENTER_VERTICAL
        header.setPadding(dp(6), 0, dp(6), 0)
        header.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val all = TextView(activity)
        all.text = Lang.t("See All ›", "មើលទាំងអស់ ›")
        all.textSize = 12f
        all.setTextColor(accent)
        all.setPadding(dp(8), dp(4), 0, dp(4))
        all.setOnClickListener { showAll() }
        header.addView(all)
        card.addView(header)

        val row = LinearLayout(activity)
        row.setPadding(0, dp(12), 0, 0)

        fun chip(letter: String, name: String, background: Drawable, colour: Int): View {
            val column = LinearLayout(activity)
            column.orientation = LinearLayout.VERTICAL
            column.gravity = Gravity.CENTER_HORIZONTAL
            val square = TextView(activity)
            square.text = letter
            square.gravity = Gravity.CENTER
            square.textSize = 18f
            square.includeFontPadding = false
            square.setTypeface(null, Typeface.BOLD)
            square.setTextColor(colour)
            square.background = background
            column.addView(square, LinearLayout.LayoutParams(dp(38), dp(38)))
            val label = TextView(activity)
            label.text = name
            label.textSize = 8.5f
            label.maxLines = 1
            label.gravity = Gravity.CENTER
            label.setTextColor(soft)
            label.setPadding(0, dp(6), 0, 0)
            column.addView(label)
            return column
        }

        val cell = { LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
        for (platform in platforms) {
            val square = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor(platform.top), Color.parseColor(platform.bottom))
            )
            square.cornerRadius = dp(11).toFloat()
            square.setStroke(dp(1), Color.parseColor("#80FFFFFF"))
            // If you add your own picture, for example res/drawable/logo_tiktok.png,
            // it is shown instead of the letter
            val own = ownPicture(activity, platform.file)
            val item = if (own == null) chip(platform.letter, platform.name, square, Color.WHITE)
                else chip("", platform.name, own, Color.WHITE)
            row.addView(item, cell())
        }
        val more = chip("•••", Lang.t("More", "ទៀត"), glass(activity, 11, dark), accent)
        more.setOnClickListener { showAll() }
        row.addView(more, cell())
        card.addView(row)
    }

    // A picture added to res/drawable by the app owner, or null when there is none
    private fun ownPicture(activity: AppCompatActivity, name: String): Drawable? {
        val id = activity.resources.getIdentifier(name, "drawable", activity.packageName)
        if (id == 0) return null
        val options = BitmapFactory.Options()
        options.inScaled = false
        val bitmap = BitmapFactory.decodeResource(activity.resources, id, options) ?: return null
        return BitmapDrawable(activity.resources, bitmap)
    }

    // Home / Downloads / History / Settings
    private fun addBottomBar(
        activity: AppCompatActivity,
        root: ViewGroup,
        scroll: ScrollView,
        content: LinearLayout,
        dark: Boolean,
        onSettings: () -> Unit
    ) {
        val density = activity.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        val bar = bottomBar(activity, dark, 0, listOf(
            { scroll.smoothScrollTo(0, 0) },
            { showDownloads(activity) },
            { History.show(activity) },
            { onSettings() }
        ))
        val screen = activity.resources.displayMetrics.widthPixels
        val width = if (screen > dp(600)) dp(600) else FrameLayout.LayoutParams.MATCH_PARENT
        val params = FrameLayout.LayoutParams(width, dp(68), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        params.setMargins(dp(12), 0, dp(12), dp(10))
        root.addView(bar, params)

        // Leave room so the last card can scroll above the bar
        content.setPadding(content.paddingLeft, content.paddingTop, content.paddingRight, dp(92))
    }

    // Goes to the progress rows on the home screen
    fun showDownloads(activity: AppCompatActivity) {
        val root = activity.findViewById<ViewGroup>(android.R.id.content)
        val scroll = root.getChildAt(0) as? ScrollView ?: return
        val content = scroll.getChildAt(0) as? LinearLayout ?: return
        // The progress rows are placed after the progress bar
        val progress = content.findViewById<View>(R.id.progressBar)
        val rows = content.getChildAt(content.indexOfChild(progress) + 1) as? ViewGroup
        if (rows != null && rows.childCount > 0) {
            scroll.smoothScrollTo(0, content.height)
        } else {
            android.widget.Toast.makeText(
                activity,
                Lang.t("No downloads running", "មិនមានការទាញយកទេ"),
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
    }

    // The bar itself. active: 0 Home, 1 Downloads, 2 History, 3 Settings
    fun bottomBar(
        activity: AppCompatActivity,
        dark: Boolean,
        active: Int,
        actions: List<() -> Unit>
    ): LinearLayout {
        val density = activity.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val accent = ContextCompat.getColor(activity, R.color.accent)
        val soft = Color.parseColor(if (dark) "#B6BEDD" else "#5B73AE")

        val bar = LinearLayout(activity)
        // A solid base under the glass keeps the labels readable while the page scrolls behind
        val base = GradientDrawable()
        base.cornerRadius = dp(28).toFloat()
        base.setColor(Color.parseColor(if (dark) "#F21E2133" else "#E6EEF1FF"))
        bar.background = LayerDrawable(arrayOf(base, glass(activity, 28, dark)))
        bar.setPadding(dp(6), dp(6), dp(6), dp(6))

        val labels = listOf(
            Lang.t("Home", "ទំព័រដើម"),
            Lang.t("Downloads", "ការទាញយក"),
            Lang.t("History", "ប្រវត្តិ"),
            Lang.t("Settings", "ការកំណត់")
        )
        for ((kind, label) in labels.withIndex()) {
            val colour = if (kind == active) accent else soft
            val view = TextView(activity)
            view.text = label
            view.textSize = 11f
            view.maxLines = 1
            view.gravity = Gravity.CENTER
            view.setTextColor(colour)
            val icon = NavIcon(kind, colour)
            icon.setBounds(0, 0, dp(22), dp(22))
            view.setCompoundDrawables(null, icon, null, null)
            view.compoundDrawablePadding = dp(2)
            view.setPadding(0, dp(6), 0, dp(4))
            if (kind == active) view.background = glass(activity, 22, dark)
            view.setOnClickListener { actions[kind]() }
            bar.addView(view, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        }
        return bar
    }

    // Soft blue and purple light behind the glass
    private class Backdrop(private val dark: Boolean) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun draw(canvas: Canvas) {
            val w = bounds.width().toFloat()
            val h = bounds.height().toFloat()
            if (w <= 0f || h <= 0f) return

            val colours = if (dark) intArrayOf(Color.parseColor("#0F111A"), Color.parseColor("#171B36"), Color.parseColor("#1B1530"))
            else intArrayOf(Color.parseColor("#E9EEFF"), Color.parseColor("#D6E4FF"), Color.parseColor("#EFE6FF"))
            paint.shader = LinearGradient(0f, 0f, w, h, colours, null, Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, h, paint)

            glow(canvas, w * 0.95f, h * 0.12f, w * 0.7f, if (dark) "#336C47FF" else "#66C9B8FF")
            glow(canvas, 0f, h * 0.55f, w * 0.8f, if (dark) "#26338BFF" else "#59A9D4FF")
            glow(canvas, w, h * 0.9f, w * 0.75f, if (dark) "#22FF4FD8" else "#4DF3C4FF")
        }

        private fun glow(canvas: Canvas, x: Float, y: Float, radius: Float, colour: String) {
            paint.shader = RadialGradient(x, y, radius, Color.parseColor(colour), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            canvas.drawCircle(x, y, radius, paint)
        }

        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: ColorFilter?) {}
        override fun getOpacity(): Int = PixelFormat.OPAQUE
    }

    // Small symbols for the bottom bar, drawn on a 24 x 24 grid
    private class NavIcon(private val kind: Int, colour: Int) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colour
            strokeWidth = 2.2f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        override fun draw(canvas: Canvas) {
            canvas.save()
            canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
            canvas.scale(bounds.width() / 24f, bounds.height() / 24f)
            val path = Path()
            when (kind) {
                0 -> {
                    // House
                    paint.style = Paint.Style.FILL
                    path.moveTo(12f, 2.5f)
                    path.lineTo(22f, 11f)
                    path.lineTo(19f, 11f)
                    path.lineTo(19f, 21f)
                    path.lineTo(14f, 21f)
                    path.lineTo(14f, 15f)
                    path.lineTo(10f, 15f)
                    path.lineTo(10f, 21f)
                    path.lineTo(5f, 21f)
                    path.lineTo(5f, 11f)
                    path.lineTo(2f, 11f)
                    path.close()
                    canvas.drawPath(path, paint)
                }
                1 -> {
                    // Download arrow
                    paint.style = Paint.Style.STROKE
                    canvas.drawLine(12f, 3f, 12f, 15f, paint)
                    path.moveTo(7f, 10.5f)
                    path.lineTo(12f, 15.5f)
                    path.lineTo(17f, 10.5f)
                    canvas.drawPath(path, paint)
                    canvas.drawLine(5f, 20.5f, 19f, 20.5f, paint)
                }
                2 -> {
                    // Clock
                    paint.style = Paint.Style.STROKE
                    canvas.drawCircle(12f, 12f, 9f, paint)
                    path.moveTo(12f, 7f)
                    path.lineTo(12f, 12f)
                    path.lineTo(15.5f, 14f)
                    canvas.drawPath(path, paint)
                }
                else -> {
                    // Gear
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 3.6f
                    canvas.drawCircle(12f, 12f, 5.5f, paint)
                    paint.strokeWidth = 3f
                    for (step in 0 until 8) {
                        canvas.save()
                        canvas.rotate(step * 45f, 12f, 12f)
                        canvas.drawLine(12f, 3f, 12f, 5f, paint)
                        canvas.restore()
                    }
                }
            }
            canvas.restore()
        }

        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: ColorFilter?) {}
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    // Used by the quality cards
    fun edge(dark: Boolean): Int = Color.parseColor(if (dark) "#40FFFFFF" else "#FFFFFFFF")

    fun iconShine(canvas: Canvas) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, 0f, 22f,
            Color.parseColor("#73FFFFFF"), Color.parseColor("#0DFFFFFF"), Shader.TileMode.CLAMP)
        canvas.drawRoundRect(RectF(2f, 1.5f, 42f, 21f), 10f, 10f, paint)
    }
}
