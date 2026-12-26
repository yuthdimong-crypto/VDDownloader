package com.vddownloader

import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.os.Environment
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var urlInput: EditText
    private lateinit var downloadBtn: Button
    private lateinit var btn4k: Button
    private lateinit var btn1080: Button
    private lateinit var btn720: Button
    private lateinit var btnMp3: Button
    private lateinit var updateBtn: Button
    private lateinit var progressBar: ProgressBar
    private lateinit var statusText: TextView

    private var engineReady = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        urlInput = findViewById(R.id.urlInput)
        downloadBtn = findViewById(R.id.downloadBtn)
        btn4k = findViewById(R.id.btn4k)
        btn1080 = findViewById(R.id.btn1080)
        btn720 = findViewById(R.id.btn720)
        btnMp3 = findViewById(R.id.btnMp3)
        updateBtn = findViewById(R.id.updateBtn)
        progressBar = findViewById(R.id.progressBar)
        statusText = findViewById(R.id.statusText)

        findViewById<Button>(R.id.pasteBtn).setOnClickListener { pasteFromClipboard() }
        downloadBtn.setOnClickListener { startDownload("1080", false) }
        btn4k.setOnClickListener { startDownload("2160", false) }
        btn1080.setOnClickListener { startDownload("1080", false) }
        btn720.setOnClickListener { startDownload("720", false) }
        btnMp3.setOnClickListener { startDownload("best", true) }
        updateBtn.setOnClickListener { manualUpdate() }

        handleShareIntent(intent)
        initEngine()
    }

    // Load yt-dlp and ffmpeg, then auto-update yt-dlp. The first start can take a while.
    private fun initEngine() {
        lifecycleScope.launch {
            statusText.text = "Preparing downloader (first start may take a minute)..."
            try {
                withContext(Dispatchers.IO) {
                    YoutubeDL.getInstance().init(applicationContext)
                    FFmpeg.getInstance().init(applicationContext)
                    // Auto update yt-dlp. If it fails (e.g. no internet), keep the current version.
                    try {
                        YoutubeDL.getInstance().updateYoutubeDL(applicationContext)
                    } catch (e: Exception) {
                        // ignore update errors
                    }
                }
                engineReady = true
                setDownloadButtonsEnabled(true)
                statusText.text = "Ready"
            } catch (e: Exception) {
                statusText.text = "Engine failed to start: ${e.message}"
            }
        }
    }

    // Manual update when the user taps the Auto update button.
    private fun manualUpdate() {
        if (!engineReady) {
            toast("Still preparing, please wait")
            return
        }
        setDownloadButtonsEnabled(false)
        statusText.text = "Updating yt-dlp..."
        lifecycleScope.launch {
            val message = withContext(Dispatchers.IO) {
                try {
                    YoutubeDL.getInstance().updateYoutubeDL(applicationContext)
                    "Update finished"
                } catch (e: Exception) {
                    "Update failed: ${e.message}"
                }
            }
            setDownloadButtonsEnabled(true)
            statusText.text = message
        }
    }

    private fun setDownloadButtonsEnabled(enabled: Boolean) {
        listOf(downloadBtn, btn4k, btn1080, btn720, btnMp3).forEach { it.isEnabled = enabled }
    }

    private fun startDownload(quality: String, audioOnly: Boolean) {
        if (!engineReady) {
            toast("Still preparing, please wait")
            return
        }
        val url = urlInput.text.toString().trim()
        if (!url.startsWith("http")) {
            toast("Paste a valid link")
            return
        }
        // App folder on the phone: Android/data/com.vddownloader/files/Movies
        val outDir = getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: filesDir
        outDir.mkdirs()

        setDownloadButtonsEnabled(false)
        progressBar.progress = 0
        statusText.text = "Starting..."

        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runDownload(url, quality, audioOnly, outDir)
            }
            setDownloadButtonsEnabled(true)
            statusText.text = result
        }
    }

    // Runs on a background thread (called from Dispatchers.IO).
    private fun runDownload(url: String, quality: String, audioOnly: Boolean, outDir: File): String {
        val request = YoutubeDLRequest(url).apply {
            addOption("--no-playlist")
            addOption("--no-warnings")
            addOption("-o", File(outDir, "%(title).150B [%(id)s].%(ext)s").absolutePath)
            if (audioOnly) {
                addOption("-f", "ba/b")
                addOption("-x")
                addOption("--audio-format", "mp3")
            } else {
                addOption("-f", buildFormat(quality))
                addOption("--merge-output-format", "mp4")
            }
        }
        return try {
            val response = YoutubeDL.getInstance().execute(request, null) { progress, _, _ ->
                runOnUiThread {
                    progressBar.progress = progress.toInt()
                    statusText.text = "Downloading ${progress.toInt()}%"
                }
            }
            if (response.exitCode == 0) {
                "Saved to: ${outDir.absolutePath}"
            } else {
                "Failed: ${response.err.takeLast(300)}"
            }
        } catch (e: Exception) {
            "Failed: ${e.message}"
        }
    }

    // Cap the height and prefer mp4.
    private fun buildFormat(quality: String): String {
        if (quality == "best") return "bv*+ba/b"
        val h = quality.toInt()
        return "bv*[height<=$h][ext=mp4]+ba[ext=m4a]/bv*[height<=$h]+ba/b[height<=$h]/b"
    }

    // Pick up a link shared from another app (e.g. the YouTube app's Share button).
    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val shared = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
        urlInput.setText(extractUrl(shared) ?: shared.trim())
    }

    private fun pasteFromClipboard() {
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        val text = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()
        if (text.isNullOrBlank()) {
            toast("Clipboard is empty")
        } else {
            urlInput.setText(extractUrl(text) ?: text.trim())
        }
    }

    private fun extractUrl(text: String): String? =
        Regex("https?://\\S+").find(text)?.value

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
