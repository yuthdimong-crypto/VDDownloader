package com.vddownloader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

// Vimeo now asks for sign-in on vimeo.com pages. Public videos still play in its
// embed player, so this gives the player address for a vimeo.com link
fun vimeoPlayerUrl(url: String): String? {
    val match = Regex("""^https?://(?:www\.)?vimeo\.com/(\d+)(?:/([0-9a-f]+))?""").find(url)
        ?: return null
    val id = match.groupValues[1]
    // Unlisted videos have a second part that must be kept
    val hash = match.groupValues[2]
    val player = "https://player.vimeo.com/video/$id"
    return if (hash.isEmpty()) player else "$player?h=$hash"
}

// Shows the thumbnail, title and duration of the first link before downloading
class PreviewCard(
    private val activity: AppCompatActivity,
    private val input: EditText,
    private val isReady: () -> Boolean
) {
    private class Info(val title: String, val details: String, val image: Bitmap?)

    private val density = activity.resources.displayMetrics.density
    private fun dp(value: Int) = (value * density).toInt()

    private val image = ImageView(activity)
    private val title = TextView(activity)
    private val details = TextView(activity)
    private val card = LinearLayout(activity)

    private var job: Job? = null
    private var shownUrl = ""

    init {
        buildCard()
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                onTextUpdated(s?.toString() ?: "")
            }
        })
    }

    // Places the card just under the link box
    private fun buildCard() {
        card.orientation = LinearLayout.HORIZONTAL
        card.gravity = Gravity.CENTER_VERTICAL
        card.background = ContextCompat.getDrawable(activity, R.drawable.bg_card)
        card.setPadding(dp(12), dp(12), dp(12), dp(12))
        card.visibility = View.GONE

        image.scaleType = ImageView.ScaleType.CENTER_CROP
        image.background = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(ContextCompat.getColor(activity, R.color.app_bg))
        }
        image.clipToOutline = true
        card.addView(image, LinearLayout.LayoutParams(dp(120), dp(80)))

        val column = LinearLayout(activity)
        column.orientation = LinearLayout.VERTICAL

        title.textSize = 14f
        title.maxLines = 3
        title.ellipsize = TextUtils.TruncateAt.END
        title.setTextColor(ContextCompat.getColor(activity, R.color.text_dark))
        column.addView(title)

        details.textSize = 12f
        details.setPadding(0, dp(4), 0, 0)
        details.setTextColor(ContextCompat.getColor(activity, R.color.text_secondary))
        column.addView(details)

        val columnParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        columnParams.leftMargin = dp(12)
        card.addView(column, columnParams)

        val pill = input.parent as View
        val content = pill.parent as ViewGroup
        val cardParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        cardParams.topMargin = dp(12)
        content.addView(card, content.indexOfChild(pill) + 1, cardParams)
    }

    private fun onTextUpdated(text: String) {
        val urls = Regex("""https?://\S+""").findAll(text).map { it.value }.distinct().toList()
        val first = urls.firstOrNull()

        if (first == null) {
            job?.cancel()
            shownUrl = ""
            card.visibility = View.GONE
            return
        }
        if (first == shownUrl) return

        shownUrl = first
        job?.cancel()
        job = activity.lifecycleScope.launch {
            delay(700) // wait until typing stops

            card.visibility = View.VISIBLE
            image.setImageDrawable(null)
            title.text = Lang.t("Loading video info...", "កំពុងរកព័ត៌មានវីដេអូ...")
            details.text = ""

            while (!isReady()) delay(500)

            val info = withContext(Dispatchers.IO) { fetch(first) }
            if (first != shownUrl) return@launch

            if (info == null) {
                title.text = Lang.t("No preview for this link", "មិនអាចបង្ហាញ link នេះជាមុនបានទេ")
                details.text = Lang.t("You can still tap Download", "អ្នកនៅតែអាចចុចទាញយកបាន")
            } else {
                title.text = info.title
                val more = if (urls.size > 1) Lang.t("  •  +${urls.size - 1} more link(s)", "  •  +${urls.size - 1} link ទៀត") else ""
                details.text = info.details + more
                image.setImageBitmap(info.image)
            }
        }
    }

    // Asks yt-dlp for the video details without downloading the video
    private fun fetch(url: String): Info? {
        return try {
            val request = YoutubeDLRequest(url)
            request.addOption("--dump-json")
            request.addOption("--no-playlist")
            request.addOption("--no-warnings")
            val json = JSONObject(YoutubeDL.getInstance().execute(request).out)

            val name = if (json.isNull("title")) Lang.t("Video", "វីដេអូ") else json.optString("title")
            val seconds = json.optDouble("duration", 0.0).toInt()
            val source = if (json.isNull("extractor_key")) "" else json.optString("extractor_key")
            val time = if (seconds > 0) formatTime(seconds) else ""
            val line = listOf(source, time).filter { it.isNotEmpty() }.joinToString("  •  ")
            val picture = if (json.isNull("thumbnail")) "" else json.optString("thumbnail")

            Info(name, line, loadImage(picture))
        } catch (e: Exception) {
                        val rednote = Regex("""https://www\.rednote\.com/(discovery/item|explore)/\S+""")
                .find(e.message ?: "")?.value
            // A Pinterest pin with no video: show its picture instead
            if (PinterestImage.matches(url) &&
                e.message?.contains("No video formats", ignoreCase = true) == true
            ) {
                PinterestImage.read(url)?.let { pin ->
                    val kind = "Pinterest  •  " + Lang.t("Image", "រូបភាព")
                    return Info(pin.title, kind, loadImage(pin.picture))
                }
            }

            val vimeo = vimeoPlayerUrl(url)
            if (vimeo != null && e.message?.contains("logged-in") == true) {
                fetch(vimeo)
            } else if (rednote != null && !url.contains("xiaohongshu.com")) {
                fetch(rednote.replace("www.rednote.com", "www.xiaohongshu.com"))
            } else {
                null
            }
        }
    }

    private fun formatTime(total: Int): String {
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    private fun loadImage(address: String): Bitmap? {
        if (address.isEmpty()) return null
        return try {
            val link = URL(address.replaceFirst("http://", "https://"))
            val connection = link.openConnection() as HttpURLConnection
            connection.connectTimeout = 10000
            connection.readTimeout = 10000
            val bytes = connection.inputStream.use { it.readBytes() }

            // Shrink large pictures to save memory
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= dp(120)) sample *= 2

            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        } catch (e: Exception) {
            null
        }
    }
}
