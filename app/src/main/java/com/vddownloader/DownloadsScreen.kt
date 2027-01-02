package com.vddownloader

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.text.TextUtils
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDialog
import androidx.core.content.ContextCompat
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

// Remembers what is downloading right now, for the Downloads page and the bottom bar
object Downloads {

    class Item(val index: Int, val url: String) {
        val platform = Downloads.platformName(url)
        var title = url
        @Volatile var picture: Bitmap? = null
        var percent = 0
        var speed = ""
        var error: String? = null
        var stopped = false
        @Volatile var cancelled = false
        @Volatile var processId: String? = null
        // Addresses of the files this link was saved as
        val saved = mutableListOf<String>()
    }

    // Counts the pictures written to disk, so an open page knows to redraw
    var pictures = 0
        private set
    @Volatile private var appContext: Context? = null

    // The website's picture is kept for the Completed list
    fun pictureFile(context: Context, uri: String): File =
        File(File(context.filesDir, "thumbs").apply { mkdirs() }, "${uri.hashCode()}.jpg")

    fun keepPicture(context: Context, uri: Uri, processId: String?) {
        val item = processId?.let { byProcess[it] } ?: return
        appContext = context.applicationContext
        synchronized(item) {
            item.saved.add(uri.toString())
            writePictures(item)
        }
    }

    // Runs when the file is saved and again when the picture arrives, whichever is later
    private fun writePictures(item: Item) {
        val context = appContext ?: return
        val picture = item.picture ?: return
        for (uri in item.saved) {
            try {
                pictureFile(context, uri).outputStream().use {
                    picture.compress(Bitmap.CompressFormat.JPEG, 85, it)
                }
            } catch (e: Exception) {
                // The list still works without the picture
            }
        }
        if (item.saved.isNotEmpty()) main.post {
            pictures++
            changed()
        }
    }

    val items = mutableListOf<Item>()

    // True while the Settings page is open underneath
    var settingsOpen = false

    // The open Downloads page asks to be told about changes
    var onChange: (() -> Unit)? = null

    private val main = Handler(Looper.getMainLooper())
    private val byProcess = ConcurrentHashMap<String, Item>()
    private val byIndex = ConcurrentHashMap<Int, Item>()
    private val badges = WeakHashMap<TextView, CharSequence>()

    fun start(urls: List<String>) {
        items.clear()
        byProcess.clear()
        byIndex.clear()
        urls.forEachIndexed { index, url ->
            val item = Item(index, url)
            items.add(item)
            byIndex[index] = item
        }
        changed()
        loadDetails(items.toList())
    }

    fun attach(index: Int, processId: String) {
        val item = byIndex[index] ?: return
        item.processId = processId
        byProcess[processId] = item
    }

    fun cancelled(processId: String): Boolean = byProcess[processId]?.cancelled == true

    fun platformOf(processId: String?): String =
        processId?.let { byProcess[it]?.platform } ?: ""

    fun cancel(item: Item) {
        item.cancelled = true
        item.processId?.let { YoutubeDL.getInstance().destroyProcessById(it) }
        changed()
    }

    fun progress(index: Int, percent: Int) {
        val item = byIndex[index] ?: return
        item.percent = percent.coerceIn(0, 100)
        changed()
    }

    // Reads the size, speed and file name from a line printed by yt-dlp
    fun line(processId: String, text: String) {
        main.post {
            val item = byProcess[processId] ?: return@post
            val size = Regex("""of\s+~?\s*([\d.]+\w+)""").find(text)?.groupValues?.get(1)
            val rate = Regex("""at\s+([\d.]+\w+/s)""").find(text)?.groupValues?.get(1)
            if (size != null) item.speed = if (rate != null) "$size  •  $rate" else size
            if (item.title == item.url && text.contains("Destination: ")) {
                item.title = text.substringAfter("Destination: ").substringAfterLast('/')
                    .substringBeforeLast(" [")
            }
            changed()
        }
    }

    // A finished download leaves this list and shows under Completed
    fun done(index: Int) {
        val item = byIndex[index] ?: return
        items.remove(item)
        changed()
    }

    fun fail(index: Int, message: String, stopped: Boolean) {
        val item = byIndex[index] ?: return
        item.error = message
        item.stopped = stopped
        changed()
    }

    // Shows the percent in place of the word "Downloads" in the bottom bar
    fun watch(label: TextView) {
        badges[label] = label.text
        changed()
    }

    private fun changed() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { changed() }
            return
        }
        val running = items.filter { it.error == null }
        for ((label, word) in badges) {
            label.text = if (running.isEmpty()) word else "${running.sumOf { it.percent } / running.size}%"
        }
        onChange?.invoke()
    }

    fun platformName(url: String): String {
        val host = (Uri.parse(url).host ?: "").lowercase().removePrefix("www.")
        fun on(domain: String) = host == domain || host.endsWith(".$domain")
        return when {
            on("tiktok.com") -> "TikTok"
            on("instagram.com") -> "Instagram"
            on("x.com") || on("twitter.com") -> "X (Twitter)"
            on("youtube.com") || on("youtu.be") -> "YouTube"
            on("facebook.com") || on("fb.watch") -> "Facebook"
            on("pinterest.com") || on("pin.it") -> "Pinterest"
            on("vimeo.com") -> "Vimeo"
            on("bilibili.com") || on("b23.tv") -> "Bilibili"
            on("weibo.com") -> "Weibo"
            on("rednote.com") || on("xiaohongshu.com") || on("xhslink.com") -> "rednote"
            else -> host
        }
    }

    // Title and thumbnail for each link, asked one after another
    private fun loadDetails(list: List<Item>) {
        Thread {
            for (item in list) {
                if (item !in byIndex.values || item.cancelled) continue
                try {
                    val request = YoutubeDLRequest(vimeoPlayerUrl(item.url) ?: item.url)
                    request.addOption("--dump-json")
                    request.addOption("--no-playlist")
                    request.addOption("--no-warnings")
                    val json = JSONObject(YoutubeDL.getInstance().execute(request).out)
                    val name = if (json.isNull("title")) "" else json.optString("title")
                    val picture = if (json.isNull("thumbnail")) null else download(json.optString("thumbnail"))
                    synchronized(item) {
                        item.picture = picture
                        writePictures(item)
                    }
                    main.post {
                        if (name.isNotEmpty()) item.title = name
                        changed()
                    }
                } catch (e: Exception) {
                    // The card still works without a title or picture
                }
            }
        }.start()
    }

    private fun download(address: String): Bitmap? {
        return try {
            val connection = URL(address).openConnection() as HttpURLConnection
            connection.connectTimeout = 10000
            connection.readTimeout = 10000
            val bytes = connection.inputStream.use { it.readBytes() }
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
            val options = BitmapFactory.Options().apply {
                inSampleSize = (size.outWidth / 320).coerceAtLeast(1)
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        } catch (e: Exception) {
            null
        }
    }
}

// The "Downloads & History" page with two tabs
class DownloadsScreen(private val activity: AppCompatActivity, private var tab: Int) {

    private class Holder(
        val title: TextView,
        val image: ImageView,
        val bar: ProgressBar,
        val percent: TextView,
        val status: TextView
    )

    private val density = activity.resources.displayMetrics.density
    private fun dp(value: Int) = (value * density).toInt()
    private val dark = (activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES
    private val accent = ContextCompat.getColor(activity, R.color.accent)
    private val navy = ContextCompat.getColor(activity, R.color.text_dark)
    private val soft = Color.parseColor(if (dark) "#B6BEDD" else "#4B639E")
    private val red = Color.parseColor("#E53935")

    private val dialog = AppCompatDialog(activity, R.style.Theme_VDDownloader)
    private val tabs = LinearLayout(activity)
    private val list = LinearLayout(activity)
    private val page = LinearLayout(activity)
    private var bar: View? = null

    private val holders = HashMap<Downloads.Item, Holder>()
    private var shown = ""
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newFixedThreadPool(3)

    fun show() {
        page.orientation = LinearLayout.VERTICAL
        page.gravity = Gravity.CENTER_HORIZONTAL
        page.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            if (dark) intArrayOf(Color.parseColor("#0F111A"), Color.parseColor("#171B36"), Color.parseColor("#1B1530"))
            else intArrayOf(Color.parseColor("#E9EEFF"), Color.parseColor("#D6E4FF"), Color.parseColor("#EFE6FF"))
        )

        val screen = activity.resources.displayMetrics.widthPixels
        val width = if (screen > dp(600)) dp(600) else LinearLayout.LayoutParams.MATCH_PARENT

        val top = LinearLayout(activity)
        top.orientation = LinearLayout.VERTICAL
        top.setPadding(dp(14), dp(12), dp(14), 0)
        val titleRow = LinearLayout(activity)
        titleRow.gravity = Gravity.CENTER_VERTICAL
        val back = text("←", 26f, accent)
        back.setPadding(dp(4), 0, dp(16), 0)
        back.setOnClickListener { dialog.dismiss() }
        titleRow.addView(back)
        titleRow.addView(text(Lang.t("Downloads & History", "ការទាញយក និងប្រវត្តិ"), 21f, navy, true))
        top.addView(titleRow)
        tabs.background = GlassUi.glass(activity, 14, dark)
        tabs.setPadding(dp(4), dp(4), dp(4), dp(4))
        val tabsParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        tabsParams.topMargin = dp(12)
        top.addView(tabs, tabsParams)
        page.addView(top, LinearLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT))

        list.orientation = LinearLayout.VERTICAL
        list.setPadding(dp(14), dp(4), dp(14), dp(12))
        val scroll = ScrollView(activity)
        scroll.addView(list)
        page.addView(scroll, LinearLayout.LayoutParams(width, 0, 1f))

        dialog.supportRequestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(page, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        dialog.window?.let { window ->
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            window.statusBarColor = Color.parseColor(if (dark) "#0F111A" else "#E9EEFF")
            window.navigationBarColor = Color.parseColor(if (dark) "#1B1530" else "#EFE6FF")
        }
        dialog.setOnDismissListener {
            Downloads.onChange = null
            worker.shutdown()
        }
        Downloads.onChange = { refresh() }
        select(tab)
        dialog.show()
    }

    private fun select(which: Int) {
        tab = which
        shown = ""
        refresh()

        bar?.let { page.removeView(it) }
        val screen = activity.resources.displayMetrics.widthPixels
        val width = if (screen > dp(600)) dp(600) else LinearLayout.LayoutParams.MATCH_PARENT
        val newBar = GlassUi.bottomBar(activity, dark, if (tab == 0) 1 else 2, listOf(
            { dialog.dismiss() },
            { select(0) },
            { select(1) },
            {
                dialog.dismiss()
                if (!Downloads.settingsOpen) activity.findViewById<View>(R.id.settingsBtn).performClick()
            }
        ))
        val params = LinearLayout.LayoutParams(width, dp(68))
        params.setMargins(dp(12), dp(4), dp(12), dp(10))
        page.addView(newBar, params)
        bar = newBar
    }

    // Rebuilds only when a card appears, leaves or changes kind, so buttons stay easy to tap
    private fun refresh() {
        val history = History.items(activity)
        val key = "$tab|${history.length()}|${Downloads.pictures}|" +
            Downloads.items.joinToString { "${it.index}:${it.error != null}:${it.cancelled}" } + "|" +
            (if (history.length() > 0) history.getJSONObject(0).optString("uri") else "")
        if (key != shown) {
            shown = key
            buildTabs(history.length())
            list.removeAllViews()
            holders.clear()
            if (tab == 0) {
                if (Downloads.items.isEmpty()) empty(Lang.t("No downloads running", "មិនមានការទាញយកទេ"))
                for (item in Downloads.items) add(activeCard(item))
            } else {
                if (history.length() == 0) empty(Lang.t("No downloads yet", "មិនទាន់មានការទាញយកទេ"))
                else {
                    val clear = text(Lang.t("Clear history", "លុបប្រវត្តិ"), 13f, accent, true)
                    clear.gravity = Gravity.END
                    clear.setPadding(0, dp(10), dp(6), 0)
                    clear.setOnClickListener { askClear() }
                    list.addView(clear)
                }
                for (i in 0 until history.length()) add(doneCard(history.getJSONObject(i)))
            }
        }
        for ((item, holder) in holders) update(item, holder)
    }

    private fun buildTabs(completed: Int) {
        tabs.removeAllViews()
        val running = Downloads.items.count { it.error == null }
        val labels = listOf(
            Lang.t("Downloading", "កំពុងទាញយក") + " ($running)",
            Lang.t("Completed", "រួចរាល់") + " ($completed)"
        )
        for ((index, label) in labels.withIndex()) {
            val view = text(label, 14f, if (index == tab) navy else soft, index == tab)
            view.gravity = Gravity.CENTER
            view.setPadding(0, dp(9), 0, dp(9))
            if (index == tab) view.background = GlassUi.glass(activity, 11, dark)
            view.setOnClickListener { select(index) }
            tabs.addView(view, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    private fun text(value: String, size: Float, colour: Int, bold: Boolean = false): TextView {
        val view = TextView(activity)
        view.text = value
        view.textSize = size
        view.setTextColor(colour)
        if (bold) view.setTypeface(null, Typeface.BOLD)
        return view
    }

    private fun empty(message: String) {
        val view = text(message, 14f, soft)
        view.gravity = Gravity.CENTER
        view.setPadding(0, dp(48), 0, 0)
        list.addView(view)
    }

    private fun add(view: View) {
        val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        params.topMargin = dp(10)
        list.addView(view, params)
    }

    // A card with a picture on the left and a column on the right
    private fun makeCard(image: ImageView, platform: String): Pair<LinearLayout, LinearLayout> {
        val card = LinearLayout(activity)
        card.background = GlassUi.glass(activity, 18, dark)
        card.setPadding(dp(12), dp(12), dp(12), dp(12))

        image.scaleType = ImageView.ScaleType.CENTER_CROP
        image.background = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(Color.parseColor(if (dark) "#33FFFFFF" else "#1F6C47FF"))
        }
        image.clipToOutline = true
        card.addView(image, LinearLayout.LayoutParams(dp(82), dp(104)))

        val column = LinearLayout(activity)
        column.orientation = LinearLayout.VERTICAL
        val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        params.leftMargin = dp(12)
        card.addView(column, params)

        if (platform.isNotEmpty()) {
            val line = LinearLayout(activity)
            line.gravity = Gravity.CENTER_VERTICAL
            // The same picture as on the home screen, when the owner has added one
            val file = "logo_" + platform.substringBefore(' ').lowercase()
            val id = activity.resources.getIdentifier(file, "drawable", activity.packageName)
            if (id != 0) {
                val options = BitmapFactory.Options()
                options.inScaled = false
                val logo = ImageView(activity)
                logo.setImageBitmap(BitmapFactory.decodeResource(activity.resources, id, options))
                val size = LinearLayout.LayoutParams(dp(18), dp(18))
                size.rightMargin = dp(6)
                line.addView(logo, size)
            }
            line.addView(text(platform, 12f, soft))
            column.addView(line)
        }
        return card to column
    }

    private fun title(value: String): TextView {
        val view = text(value, 14f, navy, true)
        view.maxLines = 2
        view.ellipsize = TextUtils.TruncateAt.END
        return view
    }

    private fun round(symbol: String, colour: Int, action: () -> Unit): TextView {
        val view = text(symbol, 15f, colour, true)
        view.gravity = Gravity.CENTER
        view.background = GlassUi.glass(activity, 18, dark)
        view.setOnClickListener { action() }
        val params = LinearLayout.LayoutParams(dp(36), dp(36))
        params.rightMargin = dp(8)
        view.layoutParams = params
        return view
    }

    private fun activeCard(item: Downloads.Item): View {
        val image = ImageView(activity)
        val (card, column) = makeCard(image, item.platform)

        val name = title(item.title)
        column.addView(name)

        val line = LinearLayout(activity)
        line.gravity = Gravity.CENTER_VERTICAL
        val progress = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal)
        progress.max = 100
        line.addView(progress, LinearLayout.LayoutParams(0, dp(8), 1f))
        val percent = text("", 13f, navy, true)
        percent.setPadding(dp(8), 0, 0, 0)
        line.addView(percent)
        column.addView(line)

        val status = text("", 12f, soft)
        column.addView(status)

        if (item.error == null) {
            val buttons = LinearLayout(activity)
            buttons.gravity = Gravity.END
            buttons.addView(round("✕", navy) { Downloads.cancel(item) })
            column.addView(buttons)
        }

        holders[item] = Holder(name, image, progress, percent, status)
        return card
    }

    private fun update(item: Downloads.Item, holder: Holder) {
        holder.title.text = item.title
        item.picture?.let { holder.image.setImageBitmap(it) }
        val error = item.error
        holder.bar.visibility = if (error == null) View.VISIBLE else View.GONE
        holder.percent.visibility = holder.bar.visibility
        holder.bar.progress = item.percent
        holder.percent.text = "${item.percent}%"
        holder.status.setTextColor(if (error == null || item.stopped) soft else red)
        holder.status.text = when {
            error != null -> error
            item.cancelled -> Lang.t("Cancelling...", "កំពុងបោះបង់...")
            item.processId == null -> Lang.t("Waiting", "រង់ចាំ")
            else -> Lang.t("Downloading...", "កំពុងទាញយក...") +
                (if (item.speed.isEmpty()) "" else "\n${item.speed}")
        }
    }

    private fun doneCard(entry: JSONObject): View {
        val uri = Uri.parse(entry.getString("uri"))
        val mime = entry.getString("mime")
        val name = entry.getString("name")

        val image = ImageView(activity)
        val (card, column) = makeCard(image, entry.optString("platform"))
        column.addView(title(History.cleanName(name)))

        val date = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.US).format(Date(entry.getLong("time")))
        val type = name.substringAfterLast('.', "").uppercase()
        val details = text("$date • $type", 11f, soft)
        column.addView(details)

        // Size and picture are read away from the screen thread.
        // The size is shown first, so a slow picture never holds it back
        if (!worker.isShutdown) worker.execute {
            var bytes = 0L
            try {
                activity.contentResolver.openFileDescriptor(uri, "r")?.use { bytes = it.statSize }
            } catch (e: Exception) {
                // The file was deleted or moved
            }
            main.post {
                // \u00A0 keeps the number and "MB" on the same line
                if (bytes > 0) details.text = "$date • $type • " +
                    String.format(Locale.US, "%.1f\u00A0MB", bytes / 1048576.0)
            }
            val picture = pictureOf(uri, mime)
            if (picture != null) main.post { image.setImageBitmap(picture) }
        }

        // A symbol shows until the picture is ready, or when there is none
        val holderBox = card.getChildAt(0)
        card.removeViewAt(0)
        val frame = FrameLayout(activity)
        val symbol = text(if (mime.startsWith("audio/")) "♪" else "▶", 28f, accent, true)
        symbol.gravity = Gravity.CENTER
        frame.addView(symbol, FrameLayout.LayoutParams(dp(82), dp(104)))
        frame.addView(holderBox, FrameLayout.LayoutParams(dp(82), dp(104)))
        card.addView(frame, 0, LinearLayout.LayoutParams(dp(82), dp(104)))

        val buttons = LinearLayout(activity)
        buttons.setPadding(0, dp(6), 0, 0)
        buttons.addView(round("▶", accent) { History.open(activity, entry) })
        buttons.addView(round("↗", accent) { share(uri, mime) })
        buttons.addView(View(activity), LinearLayout.LayoutParams(0, 1, 1f))
        buttons.addView(round("🗑", red) { askDelete(uri, History.cleanName(name)) })
        column.addView(buttons)
        image.setOnClickListener { History.open(activity, entry) }
        return card
    }

    // A small picture of the file: the phone's own thumbnail, or else a frame
    // from the video, the cover of the song, or the image itself
    private fun pictureOf(uri: Uri, mime: String): Bitmap? {
        val kept = Downloads.pictureFile(activity, uri.toString())
        if (kept.exists()) BitmapFactory.decodeFile(kept.path)?.let { return it }
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            try {
                return activity.contentResolver.loadThumbnail(uri, Size(320, 320), null)
            } catch (e: Exception) {
                // Try the other way below
            }
        }
        return try {
            if (mime.startsWith("image/")) {
                val options = BitmapFactory.Options().apply { inSampleSize = 4 }
                activity.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, options)
                }
            } else {
                val reader = MediaMetadataRetriever()
                try {
                    reader.setDataSource(activity, uri)
                    val full = if (mime.startsWith("video/")) reader.getFrameAtTime(1_000_000)
                    else reader.embeddedPicture?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                    full?.let {
                        val width = 320
                        Bitmap.createScaledBitmap(it, width, (it.height * width / it.width).coerceAtLeast(1), true)
                    }
                } finally {
                    reader.release()
                }
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun share(uri: Uri, mime: String) {
        try {
            val send = Intent(Intent.ACTION_SEND)
                .setType(mime)
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            activity.startActivity(Intent.createChooser(send, Lang.t("Share", "ចែករំលែក")))
        } catch (e: Exception) {
            toast(Lang.t("Cannot share this file", "មិនអាចចែករំលែក file នេះបានទេ"))
        }
    }

    // Clearing empties the whole list, so ask first
    private fun askClear() {
        glassDialog(
            activity,
            Lang.t("Clear history?", "លុបប្រវត្តិ?"),
            Lang.t("The list will be emptied. Your files stay on the phone.",
                "បញ្ជីនឹងត្រូវលុប ប៉ុន្តែ file នៅក្នុងទូរស័ព្ទដដែល។"),
            listOf(
                GlassChoice(Lang.t("Clear", "លុប"), red) {
                    History.clear(activity)
                    shown = ""
                    refresh()
                },
                GlassChoice(Lang.t("Close", "បិទ"), accent) {}
            )
        )
    }

    // Deleting removes the file from the phone, so always ask first
    private fun askDelete(uri: Uri, name: String) {
        glassDialog(
            activity,
            Lang.t("Delete this file?", "លុប file នេះ?"),
            name,
            listOf(
                GlassChoice(Lang.t("Delete file", "លុប file"), red) {
                    val deleted = try {
                        if (DocumentsContract.isDocumentUri(activity, uri)) {
                            DocumentsContract.deleteDocument(activity.contentResolver, uri)
                        } else {
                            activity.contentResolver.delete(uri, null, null) > 0
                        }
                    } catch (e: Exception) {
                        false
                    }
                    if (deleted) {
                        History.remove(activity, uri.toString())
                        shown = ""
                        refresh()
                    } else {
                        toast(Lang.t("Could not delete the file", "មិនអាចលុប file បានទេ"))
                    }
                },
                GlassChoice(Lang.t("Remove from list only", "ដកចេញពីបញ្ជីប៉ុណ្ណោះ"), accent) {
                    History.remove(activity, uri.toString())
                    shown = ""
                    refresh()
                },
                GlassChoice(Lang.t("Close", "បិទ"), accent) {}
            )
        )
    }

    private fun toast(message: String) = Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
}

// One button in a glass pop-up
class GlassChoice(val label: String, val colour: Int, val action: () -> Unit)

// A pop-up in the same crystal glass style as the pages
fun glassDialog(activity: AppCompatActivity, title: String, message: String, choices: List<GlassChoice>) {
    val density = activity.resources.displayMetrics.density
    fun dp(value: Int) = (value * density).toInt()
    val dark = (activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES
    val dialog = AppCompatDialog(activity, R.style.Theme_VDDownloader)

    val box = LinearLayout(activity)
    box.orientation = LinearLayout.VERTICAL
    box.setPadding(dp(20), dp(20), dp(20), dp(12))
    // A nearly solid base keeps the words easy to read over the page behind
    val base = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        if (dark) intArrayOf(Color.parseColor("#F21B1E33"), Color.parseColor("#F2241D3D"))
        else intArrayOf(Color.parseColor("#F2F3F6FF"), Color.parseColor("#F2E3ECFF"), Color.parseColor("#F2F3ECFF"))
    )
    base.cornerRadius = dp(24).toFloat()
    box.background = LayerDrawable(arrayOf(base, GlassUi.glass(activity, 24, dark)))

    fun line(value: String, size: Float, colour: Int): TextView {
        val view = TextView(activity)
        view.text = value
        view.textSize = size
        view.setTextColor(colour)
        view.gravity = Gravity.CENTER
        return view
    }

    val heading = line(title, 19f, ContextCompat.getColor(activity, R.color.text_dark))
    heading.setTypeface(null, Typeface.BOLD)
    box.addView(heading)
    val body = line(message, 14f, Color.parseColor(if (dark) "#B6BEDD" else "#4B639E"))
    body.maxLines = 4
    body.ellipsize = TextUtils.TruncateAt.END
    body.setPadding(0, dp(8), 0, dp(8))
    box.addView(body)

    for (choice in choices) {
        val button = line(choice.label, 15f, choice.colour)
        button.setTypeface(null, Typeface.BOLD)
        button.background = GlassUi.glass(activity, 22, dark)
        button.setOnClickListener {
            dialog.dismiss()
            choice.action()
        }
        val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44))
        params.topMargin = dp(8)
        box.addView(button, params)
    }

    dialog.supportRequestWindowFeature(Window.FEATURE_NO_TITLE)
    dialog.setContentView(box)
    dialog.window?.let { window ->
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        val screen = activity.resources.displayMetrics.widthPixels
        window.setLayout(minOf(screen - dp(48), dp(420)), ViewGroup.LayoutParams.WRAP_CONTENT)
    }
    dialog.show()
}
