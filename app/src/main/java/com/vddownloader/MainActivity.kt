package com.vddownloader

import android.content.ClipboardManager
import android.content.Context
import android.content.ContentValues
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.MimeTypeMap
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : AppCompatActivity() {

    // One row per download: a label and its own progress bar
    private class DownloadRow(val label: TextView, val bar: ProgressBar)

    private lateinit var urlInput: EditText
    private lateinit var pasteBtn: Button
    private lateinit var downloadBtn: Button   // one button: Paste -> Download -> Clear
    private lateinit var btn4k: Button
    private lateinit var btn1080: Button
    private lateinit var btn720: Button
    private lateinit var btnMp3: Button
    private lateinit var updateBtn: Button
    private lateinit var versionText: TextView
    private lateinit var parallelBtn: Button
    private lateinit var settingsBtn: Button
    private lateinit var progressBar: ProgressBar
    private lateinit var statusText: TextView
    private lateinit var resultsBox: LinearLayout

    private val rows = mutableListOf<DownloadRow>()

    private val prefs by lazy { getSharedPreferences("vd_settings", Context.MODE_PRIVATE) }

    private var engineReady = false

    // Opens the phone's folder picker, then goes back to Settings
    private val folderPicker: ActivityResultLauncher<Uri?> =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
            if (tree != null) {
                try {
                    Folder.set(this, tree)
                } catch (e: Exception) {
                    toast(Lang.t("Cannot use this folder", "មិនអាចប្រើថតនេះបានទេ"))
                }
            }
            showSettings()
        }

    // True while downloads or an update are running
    private var busy = false

    // True after a download batch has finished; the button then shows Clear
    private var finished = false

    // How many videos download at the same time (1 to 5, chosen by the user)
    private var maxParallel = 2

    // "auto" = best up to 4K (default), "2160" / "1080" / "720" = manual video, "mp3" = audio only
    private var mode = "auto"

    override fun onCreate(savedInstanceState: Bundle?) {
        // Apply Dark mode before the screen is drawn
        val darkOn = getSharedPreferences("vd_settings", Context.MODE_PRIVATE).getBoolean("dark", false)
        AppCompatDelegate.setDefaultNightMode(
            if (darkOn) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
        )

        super.onCreate(savedInstanceState)
        Lang.load(this)
        setContentView(R.layout.activity_main)
        Lang.apply(findViewById(android.R.id.content))

        urlInput = findViewById(R.id.urlInput)
        pasteBtn = findViewById(R.id.pasteBtn)
        downloadBtn = findViewById(R.id.downloadBtn)
        btn4k = findViewById(R.id.btn4k)
        btn1080 = findViewById(R.id.btn1080)
        btn720 = findViewById(R.id.btn720)
        btnMp3 = findViewById(R.id.btnMp3)
        updateBtn = findViewById(R.id.updateBtn)
        versionText = findViewById(R.id.versionText)
        parallelBtn = findViewById(R.id.parallelBtn)
        settingsBtn = findViewById(R.id.settingsBtn)
        progressBar = findViewById(R.id.progressBar)
        statusText = findViewById(R.id.statusText)

        // Hide the overall progress bar and the summary line; each link has its own row instead
        progressBar.visibility = View.GONE
        statusText.visibility = View.GONE

        maxParallel = prefs.getInt("parallel", 2).coerceIn(1, 5)

        limitWidthForTablets()
        hideBrandHeader()
        setupMultiLineInput()
        setupLinkWatcher()
        tuneLinkRow()
        addResultsBox()
        
        PreviewCard(this, urlInput) { engineReady }
        pasteBtn.setOnClickListener { pasteFromClipboard() }
        downloadBtn.setOnClickListener { onActionClick() }
        settingsBtn.setOnClickListener { showSettings() }
                if (prefs.getBoolean("reopen_settings", false)) {
            prefs.edit().remove("reopen_settings").apply()
            settingsBtn.post { showSettings() }
                }

        btn4k.setOnClickListener { selectMode("2160") }
        btn1080.setOnClickListener { selectMode("1080") }
        btn720.setOnClickListener { selectMode("720") }
        btnMp3.setOnClickListener { selectMode("mp3") }
        updateBtn.setOnClickListener { manualUpdate() }
        updateBtn.visibility = View.GONE
        parallelBtn.setOnClickListener { showParallelPicker() }

        setDownloadButtonsEnabled(false)
        setAlert(false)
        refreshQualityUi()
        refreshParallelUi()
        refreshActionButton()
        // Crystal glass look, platform chips and bottom bar (GlassUi.kt)
        GlassUi.apply(this, urlInput, downloadBtn, pasteBtn, parallelBtn, settingsBtn, btn4k) { showSettings() }
        handleShareIntent(intent)
        initEngine()
    }

    // Short messages are shown as toasts, since the status line is hidden
    private fun status(message: String) {
        toast(message)
    }

    // ---------- Settings (⚙ button) ----------

    // Opens the settings dialog. Dark mode is applied when the dialog closes.
        private fun showSettings() {
        SettingsScreen(
            this, prefs,
            { if (updateBtn.isEnabled) manualUpdate() },
            { applySavedNightMode() },
            { folderPicker.launch(null) }
        ).show()
    }
    // Switches the app theme to match the saved Dark mode setting
    private fun applySavedNightMode() {
        val wantDark = prefs.getBoolean("dark", false)
        val target = if (wantDark) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
        if (AppCompatDelegate.getDefaultNightMode() != target) {
            AppCompatDelegate.setDefaultNightMode(target)
        }
    }

    // ---------- Hide the logo and app name at the top ----------

    private fun hideBrandHeader() {
        // Root of the layout is the ScrollView; its first child holds all the content
        val scrollView = (findViewById<View>(android.R.id.content) as ViewGroup).getChildAt(0) as? ViewGroup
        val content = scrollView?.getChildAt(0) as? ViewGroup ?: return
        val logo = findFirstImageView(content) ?: return

        // Walk up from the logo to the direct child of the content, and hide that row
        var child: View = logo
        while (child.parent != content) {
            child = child.parent as? View ?: return
        }
        child.visibility = View.GONE
    }

    private fun findFirstImageView(group: ViewGroup): ImageView? {
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i)
            if (child is ImageView) return child
            if (child is ViewGroup) {
                val found = findFirstImageView(child)
                if (found != null) return found
            }
        }
        return null
    }

    // ---------- One button inside the link box: Paste -> Download -> Clear ----------

    private fun onActionClick() {
        when {
            DownloadService.active -> DownloadService.cancel()
            finished -> clearAll()
            urlInput.text.toString().isNotBlank() -> startDownloadFromMode()
            else -> pasteFromClipboard()
        }
    }

    private fun startDownloadFromMode() {
        when (mode) {
            "auto" -> startDownload("best", false)
            "mp3" -> startDownload("best", true)
            else -> startDownload(mode, false)
        }
    }

    // Shows Paste when the box is empty, Download when it has a link, Clear after a finished batch
    private fun refreshActionButton() {
        val hasText = urlInput.text.toString().isNotBlank()
        val label: String
        val tint: Int
        when {
            DownloadService.active -> {
                label = Lang.t("✕ Cancel", "✕ បោះបង់")
                tint = Color.parseColor("#E53935")
            }
            finished -> {
                label = Lang.t("✕ Clear", "✕ សម្អាត")
                tint = Color.parseColor("#111827")
            }
            hasText -> {
                label = Lang.t("Download", "ទាញយក")
                tint = ContextCompat.getColor(this, R.color.accent)
            }
            else -> {
                label = Lang.t("Paste", "បិទភ្ជាប់")
                tint = ContextCompat.getColor(this, R.color.accent)
            }
        }
        downloadBtn.text = label
        downloadBtn.backgroundTintList = ColorStateList.valueOf(tint)
        downloadBtn.isEnabled = DownloadService.active || finished || (!busy && (!hasText || engineReady))
    }

    // Typing or pasting a new link after a finished batch goes back to the Download state
    private fun setupLinkWatcher() {
        urlInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (!busy) finished = false
                refreshActionButton()
            }
        })
    }

    // Clear: empties the link box and removes the result rows
    private fun clearAll() {
        finished = false
        resultsBox.removeAllViews()
        rows.clear()
        urlInput.setText("")
        refreshActionButton()
    }

    // ---------- Link box: wider link box, small button on the right ----------

    private fun tuneLinkRow() {
        val density = resources.displayMetrics.density
        val row = downloadBtn.parent as? LinearLayout ?: return

        // The link box takes all the free width
        val inputLp = urlInput.layoutParams as? LinearLayout.LayoutParams
        if (inputLp != null) {
            inputLp.width = 0
            inputLp.weight = 1f
            inputLp.rightMargin = (2 * density).toInt()
            urlInput.layoutParams = inputLp
        }

        // Small button that sits tight on the right side
        downloadBtn.minWidth = 0
        downloadBtn.minHeight = 0
        downloadBtn.textSize = 13f
        downloadBtn.setPadding(
            (12 * density).toInt(),
            (6 * density).toInt(),
            (12 * density).toInt(),
            (6 * density).toInt()
        )
        val lp = (downloadBtn.layoutParams as? LinearLayout.LayoutParams)
            ?: LinearLayout.LayoutParams(0, 0)
        lp.width = ViewGroup.LayoutParams.WRAP_CONTENT
        lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
        lp.weight = 0f
        lp.leftMargin = (3 * density).toInt()
        downloadBtn.layoutParams = lp
        row.requestLayout()
    }

    // ---------- Per-download result rows (one row per link) ----------

    private fun addResultsBox() {
        resultsBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val parent = progressBar.parent as ViewGroup
        parent.addView(resultsBox, parent.indexOfChild(progressBar) + 1)
        // Progress is shown on the Downloads page, not on the home screen
        resultsBox.visibility = View.GONE
    }

    // Builds one label + progress bar per link, in the order they were pasted
    private fun resetRows(urls: List<String>) {
        val density = resources.displayMetrics.density
        resultsBox.removeAllViews()
        rows.clear()

        urls.forEachIndexed { index, url ->
            val label = TextView(this).apply {
                text = "${index + 1}. ${shortUrl(url)}  —  ${Lang.t("Waiting", "រង់ចាំ")}"
                textSize = 14f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_dark))
                setPadding(0, 0, 0, (4 * density).toInt())
            }
            val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                progress = 0
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    (6 * density).toInt()
                ).apply {
                    bottomMargin = (12 * density).toInt()
                }
            }
            resultsBox.addView(label)
            resultsBox.addView(bar)
            rows.add(DownloadRow(label, bar))
        }
    }

    private fun shortUrl(url: String): String =
        if (url.length > 40) url.take(40) + "…" else url

    // Keeps the "N. link" part and replaces the status after the dash
    private fun setRowText(index: Int, text: String, color: Int) {
        val row = rows.getOrNull(index) ?: return
        val urlPart = row.label.text.toString().substringBefore("  —")
        row.label.text = "$urlPart  —  $text"
        row.label.setTextColor(color)
    }

    private fun setRowProgress(index: Int, percent: Int) {
        rows.getOrNull(index)?.bar?.progress = percent
    }

    // ---------- Phone and tablet layout ----------

    // On tablets the content is centred and kept at most 600dp wide.
    // On phones the screen is narrower than 600dp, so nothing changes.
    private fun limitWidthForTablets() {
        val density = resources.displayMetrics.density
        val maxWidthPx = (600 * density).toInt()
        val screenWidthPx = resources.displayMetrics.widthPixels
        if (screenWidthPx <= maxWidthPx) return

        val scrollView = (findViewById<View>(android.R.id.content) as ViewGroup).getChildAt(0) as? ViewGroup
        val content = scrollView?.getChildAt(0) ?: return
        val lp = content.layoutParams
        if (lp is FrameLayout.LayoutParams) {
            lp.width = maxWidthPx
            lp.gravity = Gravity.CENTER_HORIZONTAL
            content.layoutParams = lp
        }
    }

    // ---------- Version info under the Auto update button ----------

    private fun appVersion(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
    } catch (e: Exception) {
        "?"
    }

    // Normal: grey "App v1.0.x".  Alert: red alert line above the same text.
    private fun showVersionInfo(alertLine: String? = null) {
        val base = "App v${appVersion()}"
        if (alertLine == null) {
            versionText.text = base
            versionText.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
        } else {
            versionText.text = "$alertLine\n$base"
            versionText.setTextColor(Color.parseColor("#E53935"))
        }
    }

    // ---------- Multi-line link box ----------

    // Makes the link box allow many links (one per line)
    private fun setupMultiLineInput() {
        urlInput.inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        urlInput.minLines = 1
        urlInput.maxLines = 10
        urlInput.gravity = Gravity.CENTER_VERTICAL or Gravity.START
        urlInput.hint = Lang.t("Paste one or more links here (one per line)", "បិទភ្ជាប់ link នៅទីនេះ")
    }

    // ---------- Simultaneous download picker (1 to 5) ----------

    private fun showParallelPicker() {
        val options = arrayOf("1", "2", "3", "4", "5")
        AlertDialog.Builder(this)
            .setTitle(Lang.t("Simultaneous downloads (1 to 5)", "ទាញយកព្រមគ្នា (1 ដល់ 5)"))
            .setItems(options) { _, which ->
                maxParallel = which + 1
                prefs.edit().putInt("parallel", maxParallel).apply()
                refreshParallelUi()
                status(Lang.t("Simultaneous downloads: $maxParallel", "ទាញយកព្រមគ្នា៖ $maxParallel"))
            }
            .show()
    }

    private fun refreshParallelUi() {
        parallelBtn.text = Lang.t("Simultaneous: $maxParallel", "ទាញយកព្រមគ្នា៖ $maxParallel")
    }

    // ---------- Alert badge on Auto update button ----------

    // Red = something needs attention (new version, error). Tapping the button clears it.
    private fun setAlert(on: Boolean, label: String = "Auto update") {
        updateBtn.text = if (on) "$label ●" else "Auto update"
        updateBtn.backgroundTintList = ColorStateList.valueOf(
            if (on) Color.parseColor("#E53935") else ContextCompat.getColor(this, R.color.card_bg)
        )
        updateBtn.setTextColor(
            if (on) Color.WHITE else ContextCompat.getColor(this, R.color.accent)
        )
        // The alert line goes under the button together with the version text
        showVersionInfo(if (on) "● $label" else null)
    }

    // ---------- Quality selection ----------

    private fun selectMode(newMode: String) {
        // Tapping the selected quality again goes back to Auto
        mode = if (mode == newMode) "auto" else newMode
        refreshQualityUi()
        status(Lang.t("Quality: ", "គុណភាព៖ ") + modeLabel(mode))
    }

    private fun modeLabel(m: String): String = when (m) {
        "auto" -> Lang.t("Auto (best up to 4K)", "ស្វ័យប្រវត្តិ (ល្អបំផុតដល់ 4K)")
        "2160" -> "4K (2160p)"
        "1080" -> "1080p HD"
        "720" -> "720p"
        else -> Lang.t("MP3 Audio", "សំឡេង MP3")
    }

        private fun refreshQualityUi() {
        val density = resources.displayMetrics.density

        // Settings button uses the same pill shape as the other buttons
        val side = (20 * density).toInt()
        settingsBtn.background = ContextCompat.getDrawable(this, R.drawable.bg_button_pill)
        settingsBtn.backgroundTintList =
            ColorStateList.valueOf(ContextCompat.getColor(this, R.color.card_bg))
        settingsBtn.setPadding(side, 0, side, 0)

        // Quality cards and the Auto chip are drawn in QualityCards.kt
        QualityCards.show(this, listOf(btn4k, btn1080, btn720, btnMp3), mode) { selectMode("auto") }
    }

    // ---------- Engine & yt-dlp update ----------

    // Returns 0 = no new version, 1 = new version installed, 2 = update failed
    private fun runYtdlUpdate(): Int {
                if (DownloadService.active) return 0
        return try {
            val status = YoutubeDL.getInstance().updateYoutubeDL(applicationContext)
            val text = status?.toString()?.uppercase() ?: ""
            if (text.contains("DONE")) 1 else 0
        } catch (e: Exception) {
            2
        }
    }

    private fun initEngine() {
        lifecycleScope.launch {
            try {
                val updateCode = withContext(Dispatchers.IO) {
                    YoutubeDL.getInstance().init(applicationContext)
                    FFmpeg.getInstance().init(applicationContext)
                    // Auto update yt-dlp at startup
                    runYtdlUpdate()
                }
                engineReady = true
                setDownloadButtonsEnabled(true)
                when (updateCode) {
                    1 -> setAlert(true, Lang.t("New version", "កំណែថ្មី"))
                    2 -> setAlert(true, Lang.t("Update failed", "Update បរាជ័យ"))
                    else -> showVersionInfo()
                }
            } catch (e: Exception) {
                status(Lang.t("Engine failed to start: ", "ម៉ាស៊ីនចាប់ផ្ដើមមិនបាន៖ ") + e.message)
                setAlert(true, Lang.t("Error", "មានបញ្ហា"))
            }
        }
    }

    private fun manualUpdate() {
        if (!engineReady) {
            toast(Lang.t("Engine is still starting, please wait", "ម៉ាស៊ីនកំពុងចាប់ផ្ដើម សូមរង់ចាំ"))
            return
        }
        setAlert(false)
        setDownloadButtonsEnabled(false)
        updateBtn.isEnabled = false
        status(Lang.t("Updating yt-dlp...", "កំពុង update yt-dlp..."))

        lifecycleScope.launch {
            val code = withContext(Dispatchers.IO) { runYtdlUpdate() }
            when (code) {
                1 -> {
                    status(Lang.t("New yt-dlp version installed", "បានដំឡើង yt-dlp កំណែថ្មី"))
                    setAlert(true, Lang.t("New version", "កំណែថ្មី"))
                }
                2 -> {
                    status(Lang.t("Update failed, check your internet connection", "Update បរាជ័យ សូមពិនិត្យអ៊ីនធឺណិត"))
                    setAlert(true, Lang.t("Update failed", "Update បរាជ័យ"))
                }
                else -> {
                    status(Lang.t("yt-dlp is already up to date", "yt-dlp ជាកំណែថ្មីបំផុតហើយ"))
                    showVersionInfo()
                }
            }
            updateBtn.isEnabled = true
            setDownloadButtonsEnabled(true)
        }
    }

    // Enables or disables the quality buttons and the action button together
    private fun setDownloadButtonsEnabled(enabled: Boolean) {
        busy = !enabled
        btn4k.isEnabled = enabled
        btn1080.isEnabled = enabled
        btn720.isEnabled = enabled
        btnMp3.isEnabled = enabled
        refreshActionButton()
    }

    // ---------- Multiple download ----------

        private fun startDownload(quality: String, audioOnly: Boolean) {
        if (!engineReady) {
            toast(Lang.t("Engine is still starting, please wait", "ម៉ាស៊ីនកំពុងចាប់ផ្ដើម សូមរង់ចាំ"))
            return
        }
        if (DownloadService.active) {
            toast(Lang.t("A download is already running", "កំពុងទាញយករួចហើយ"))
            return
        }
        val urls = extractUrls(urlInput.text.toString())
        if (urls.isEmpty()) {
            toast(Lang.t("Please paste at least one valid link", "សូមបិទភ្ជាប់ link ត្រឹមត្រូវយ៉ាងតិចមួយ"))
            return
        }

        setDownloadButtonsEnabled(false)
        finished = false
        resetRows(urls)
        Downloads.start(urls)
        DownloadService.begin(this, urls.size)
        refreshActionButton()

        DownloadService.scope.launch {
            val total = urls.size
            var failed = 0
            val semaphore = Semaphore(maxParallel)

            try {
                coroutineScope {
                    urls.mapIndexed { index, url ->
                        async(Dispatchers.IO) {
                            semaphore.withPermit {
                                withContext(Dispatchers.Main) {
                                    setRowText(
                                        index,
                                        Lang.t("Downloading...", "កំពុងទាញយក..."),
                                        ContextCompat.getColor(this@MainActivity, R.color.text_dark)
                                    )
                                }
                                val tempDir = File(cacheDir, "dl_${System.nanoTime()}").apply { mkdirs() }
                                Downloads.attach(index, tempDir.name)
                                val result = runDownload(url, quality, audioOnly, tempDir) { percent ->
                                    runOnUiThread {
                                        setRowProgress(index, percent)
                                        DownloadService.progress(index, percent)
                                        Downloads.progress(index, percent)
                                    }
                                }
                                // Counters and rows are only changed on the main thread
                                withContext(Dispatchers.Main) {
                                    if (result.startsWith("Failed")) {
                                        failed++
                                                                                val stopped = result == "Failed: Cancelled"
                                        setRowText(index, if (stopped) Lang.t("✕ Cancelled", "✕ បានបោះបង់") else "✕ ${shortError(result)}", Color.parseColor(if (stopped) "#6B7280" else "#E53935"))
                                        setRowProgress(index, 100)
                                        Downloads.fail(index, if (stopped) Lang.t("✕ Cancelled", "✕ បានបោះបង់") else "✕ ${shortError(result)}", stopped)
                                        if (!DownloadService.cancelled) setAlert(true, Lang.t("Error", "មានបញ្ហា"))
                                    } else {
                                        setRowText(index, Lang.t("✓ Saved to Gallery", "✓ បានរក្សាទុកក្នុង Gallery"), Color.parseColor("#16A34A"))
                                        setRowProgress(index, 100)
                                        Downloads.done(index)
                                    }
                                    DownloadService.itemDone(index)
                                }
                            }
                        }
                    }.awaitAll()
                }
            } finally {
                DownloadService.finish(failed)
            }

            toast(
                if (failed == 0) Lang.t("All $total download(s) saved to Gallery", "បានរក្សាទុកទាំង $total ក្នុង Gallery")
                else Lang.t("Done: ${total - failed} ok, $failed failed", "រួចរាល់៖ ជោគជ័យ ${total - failed} បរាជ័យ $failed")
            )
            // Batch finished: the action button now shows Clear
            finished = true
            setDownloadButtonsEnabled(true)
        }
    }
    // Turns the long text from yt-dlp into one short message
    private fun shortError(result: String): String {
        fun has(vararg words: String) = words.any { result.contains(it, ignoreCase = true) }
        return when {
            has("not a bot") -> Lang.t(
                "The website is blocking downloads right now. Try again later",
                "គេហទំព័រកំពុងទប់ការទាញយក។ សូមសាកម្ដងទៀតពេលក្រោយ")
            has("age-restricted", "age restricted", "confirm your age") -> Lang.t(
                "Age-restricted video. The app cannot download it",
                "វីដេអូកំណត់អាយុ។ App មិនអាចទាញយកបានទេ")
            has("private video", "video is private", "logged-in", "log in", "login required", "registered users") -> Lang.t(
                "This video needs a login. The app cannot download it",
                "វីដេអូនេះត្រូវ login។ App មិនអាចទាញយកបានទេ")
            has("video unavailable", "has been removed", "HTTP Error 404") -> Lang.t(
                "Video not found or removed",
                "រកវីដេអូមិនឃើញ ឬត្រូវបានលុប")
            has("HTTP Error 403") -> Lang.t(
                "The website refused. Try Updated engine in Settings",
                "គេហទំព័របដិសេធ។ សូមសាក Updated engine ក្នុង Settings")
            has("timed out", "failed to resolve", "getaddrinfo", "network is unreachable", "connection reset", "connection refused") -> Lang.t(
                "Internet problem. Check your connection",
                "បញ្ហា Internet។ សូមពិនិត្យការភ្ជាប់")
            has("No space left") -> Lang.t("Phone storage is full", "ទូរស័ព្ទពេញហើយ")
            has("Unsupported URL") -> Lang.t("This link is not supported", "មិនគាំទ្រ link នេះទេ")
            else -> Lang.tr(result).take(90)
        }
    }

    // onProgress is called with a percentage (0 to 100) while the file downloads
    private fun runDownload(
        url: String,
        quality: String,
        audioOnly: Boolean,
        tempDir: File,
        withSubtitles: Boolean = !audioOnly && prefs.getBoolean("subtitles", false),
        onProgress: (Int) -> Unit
    ): String {
        return try {
            val request = YoutubeDLRequest(url)
            request.addOption("--no-playlist")
            request.addOption("--no-warnings")
            // Videos split into pieces (like Vimeo) download 4 pieces at a time
            request.addOption("--concurrent-fragments", "4")
            request.addOption("-o", "${tempDir.absolutePath}/%(title).150B [%(id)s].%(ext)s")

            if (audioOnly) {
                request.addOption("-f", "ba/b")
                request.addOption("-x")
                request.addOption("--audio-format", "mp3")
            } else {
                request.addOption("-f", buildFormat(quality))
                request.addOption("--merge-output-format", "mp4")
            }

            // Khmer and English subtitles, put inside the video file
            if (withSubtitles) {
                request.addOption("--write-subs")
                request.addOption("--write-auto-subs")
                request.addOption("--sub-langs", "km,en")
                request.addOption("--embed-subs")
            }

            // Stop here if Cancel was pressed while this link was waiting
            if (!DownloadService.register(tempDir.name) || Downloads.cancelled(tempDir.name)) return "Failed: Cancelled"

            // Unique process id so several downloads can run at the same time
            val response = YoutubeDL.getInstance().execute(request, tempDir.name) { progress, _, line ->
                onProgress(progress.toInt())
                Downloads.line(tempDir.name, line)
            }

            if (DownloadService.cancelled || Downloads.cancelled(tempDir.name)) return "Failed: Cancelled"

            if (response.exitCode != 0) {
                return "Failed: ${response.err}"
            }

            val files = tempDir.listFiles()
                ?.filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") }
                // Subtitle files are already inside the video, so they are not saved
                ?.filter { it.extension.lowercase() !in setOf("vtt", "srt", "ass") }
                ?: emptyList()
            if (files.isEmpty()) {
                // A Pinterest pin with no video is a picture
                if (!audioOnly && PinterestImage.matches(url)) {
                    savePinImage(url, tempDir)?.let { return it }
                }
                return "Failed: no file was created"
            }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                return "Failed: Android 10 or newer is needed to save to Gallery"
            }

            var saved = 0
            for (file in files) {
                if (saveToGallery(file, audioOnly)) saved++
            }

            if (saved == 0) {
                "Failed: could not save to Gallery"
            } else {
                val folder = if (audioOnly) "Music/VDDownloader" else "Movies/VDDownloader"
                "Done! Saved to $folder"
            }
        } catch (e: Exception) {
            if (DownloadService.cancelled || Downloads.cancelled(tempDir.name)) return "Failed: Cancelled"

            // A Pinterest pin with no video is a picture
            if (!audioOnly && PinterestImage.matches(url) &&
                e.message?.contains("No video formats", ignoreCase = true) == true
            ) {
                savePinImage(url, tempDir)?.let { return it }
            }

            // Public Vimeo videos: try again through the embed player
            val vimeo = vimeoPlayerUrl(url)
            if (vimeo != null && e.message?.contains("logged-in") == true) {
                tempDir.listFiles()?.forEach { it.delete() }
                return runDownload(vimeo, quality, audioOnly, tempDir, withSubtitles, onProgress)
            }

            // Subtitles must never block a download, so try once more without them
            if (withSubtitles) {
                tempDir.listFiles()?.forEach { it.delete() }
                return runDownload(url, quality, audioOnly, tempDir, false, onProgress)
            }

                        // rednote.com is not known to yt-dlp yet, so retry with the old domain
            val rednote = Regex("""https://www\.rednote\.com/(discovery/item|explore)/\S+""")
                .find(e.message ?: "")?.value
            if (rednote != null && !url.contains("xiaohongshu.com")) {
                val fixed = rednote.replace("www.rednote.com", "www.xiaohongshu.com")
                return runDownload(fixed, quality, audioOnly, tempDir, withSubtitles, onProgress)
            }
                        if (e.message?.contains("No video could be found in this tweet") == true) {
                "Failed: This X post has no public video"
                                        } else if (e.message?.contains("tiktok") == true && e.message?.contains("/photo/") == true) {
                "Failed: TikTok photo posts are not supported"
                                        } else if (e.message?.contains("Unsupported URL") == true && e.message?.contains("kuaishou.com") == true) {
                "Failed: Kuaishou is not supported yet"
                                        } else if (e.message?.contains("[Douyin]") == true && e.message?.contains("Fresh cookies") == true) {
                "Failed: Douyin is not supported yet"
            } else {
                "Failed: ${e.message}"
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    // Returns the success message, or null if the picture could not be saved
    private fun savePinImage(url: String, tempDir: File): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val file = PinterestImage.download(url, tempDir) ?: return null
        if (DownloadService.cancelled || Downloads.cancelled(tempDir.name)) return "Failed: Cancelled"
        val saved = runCatching { saveToGallery(file, false) }.getOrDefault(false)
        return if (saved) "Done! Saved to Pictures/VDDownloader" else null
    }

    // Copies a finished file into the public Movies or Music folder so Gallery can show it
    private fun saveToGallery(file: File, audioOnly: Boolean): Boolean {
        val ext = file.extension.lowercase()
        val fallbackMime = if (audioOnly) "audio/mpeg" else "video/mp4"
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: fallbackMime

        // A folder picked in Settings comes first; if it fails, use the normal place
        val picked = Folder.save(this, file, mime)
        if (picked != null) {
            History.add(this, file.name, picked, mime, Downloads.platformOf(file.parentFile?.name))
            Downloads.keepPicture(this, picked, file.parentFile?.name)
            return true
        }

        val collection: Uri
        val folder: String
        if (audioOnly) {
            collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            folder = "Music/VDDownloader"
        } else if (mime.startsWith("image/")) {
            collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            folder = "Pictures/VDDownloader"
        } else {
            collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            folder = "Movies/VDDownloader"
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        val uri = contentResolver.insert(collection, values) ?: return false
        return try {
            val out = contentResolver.openOutputStream(uri) ?: return false
            out.use { o ->
                file.inputStream().use { input -> input.copyTo(o) }
            }
            val done = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            contentResolver.update(uri, done, null, null)
            History.add(this, file.name, uri, mime, Downloads.platformOf(file.parentFile?.name))
            Downloads.keepPicture(this, uri, file.parentFile?.name)
            true
        } catch (e: Exception) {
            contentResolver.delete(uri, null, null)
            false
        }
    }

    private fun buildFormat(quality: String): String =
        if (quality == "best") {
            "bv*+ba/b"
        } else {
            "bv*[height<=$quality][ext=mp4]+ba[ext=m4a]/bv*[height<=$quality]+ba/b[height<=$quality]/b"
        }

    // ---------- Link helpers ----------

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val shared = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
        val urls = extractUrls(shared)
        urlInput.setText(if (urls.isNotEmpty()) urls.joinToString("\n") else shared)
    }

    // Adds links from the clipboard on new lines, keeping links already in the box
    private fun pasteFromClipboard() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = clipboard.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString() ?: ""
        val found = extractUrls(text)
        if (found.isEmpty()) {
            toast(Lang.t("No link found in clipboard", "រកមិនឃើញ link ក្នុង clipboard"))
            return
        }

        val current = urlInput.text.toString().trim()
        val existing = extractUrls(current)
        val newOnes = found.filter { it !in existing }
        if (newOnes.isEmpty()) {
            toast(Lang.t("This link is already in the box", "link នេះមានក្នុងប្រអប់រួចហើយ"))
            return
        }

        val merged = if (current.isEmpty()) {
            newOnes.joinToString("\n")
        } else {
            current + "\n" + newOnes.joinToString("\n")
        }
        urlInput.setText(merged)
        urlInput.setSelection(merged.length)
        toast(Lang.t("${newOnes.size} link(s) added", "បានបន្ថែម ${newOnes.size} link"))
    }

    // Finds every http(s) link in the text, without duplicates
    private fun extractUrls(text: String): List<String> =
        Regex("""https?://\S+""").findAll(text).map { it.value }.distinct().toList()

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}
