package com.vddownloader

import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.os.Environment
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.Spinner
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
    private lateinit var qualitySpinner: Spinner
    private lateinit var audioCheck: CheckBox
    private lateinit var downloadBtn: Button
    private lateinit var progressBar: ProgressBar
    private lateinit var statusText: TextView

    private var engineReady = false
    private val qualities = listOf("360", "480", "720", "1080", "1440", "2160", "best")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        urlInput = findViewById(R.id.urlInput)
        qualitySpinner = findViewById(R.id.qualitySpinner)
        audioCheck = findViewById(R.id.audioCheck)
        downloadBtn = findViewById(R.id.downloadBtn)
        progressBar = findViewById(R.id.progressBar)
        statusText = findViewById(R.id.statusText)

        qualitySpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, qualities)
        qualitySpinner.setSelection(qualities.indexOf("1080"))

        findViewById<Button>(R.id.pasteBtn).setOnClickListener { pasteFromClipboard() }
        downloadBtn.setOnClickListener { startDownload() }

        handleShareIntent(intent)
        initEngine()
    }

    // Load yt-dlp and ffmpeg. The first start can take a while.
    private fun initEngine() {
        lifecycleScope.launch {
            statusText.text = "Preparing downloader (first start may take a minute)..."
            try {
                withContext(Dispatchers.IO) {
                    YoutubeDL.getInstance().init(applicationContext)
                    FFmpeg.getInstance().init(applicationContext)
                }
                engineReady = true
                downloadBtn.isEnabled = true
                statusText.text = "Ready"
            } catch (e: Exception) {
                statusText.text = "Engine failed to start: ${e.message}"
            }
        }
    }

    private fun startDownload() {
        if (!engineReady) {
            toast("Still preparing, please wait")
            return
        }
        val url = urlInput.text.toString().trim()
        if (!url.startsWith("http")) {
            toast("Paste a valid link")
            return
        }
        val quality = qualities[qualitySpinner.selectedItemPosition]
        val audioOnly = audioCheck.isChecked
        // App folder on the phone: Android/data/com.vddownloader/files/Movies
        val outDir = getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: filesDir
        outDir.mkdirs()

        downloadBtn.isEnabled = false
        progressBar.progress = 0
        statusText.text = "Starting..."

        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runDownload(url, quality, audioOnly, outDir)
            }
            downloadBtn.isEnabled = true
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

    // Same format logic as the Python version: cap the height, prefer mp4.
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
