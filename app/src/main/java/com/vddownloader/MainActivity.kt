package com.vddownloader

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.os.Environment
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private lateinit var urlInput: EditText
    private lateinit var pasteBtn: Button
    private lateinit var downloadBtn: Button
    private lateinit var btn4k: Button
    private lateinit var btn1080: Button
    private lateinit var btn720: Button
    private lateinit var btnMp3: Button
    private lateinit var updateBtn: Button
    private lateinit var progressBar: ProgressBar
    private lateinit var statusText: TextView

    private var engineReady = false

    // "auto" = best up to 4K (default), "2160" / "1080" / "720" = manual video, "mp3" = audio only
    private var mode = "auto"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        urlInput = findViewById(R.id.urlInput)
        pasteBtn = findViewById(R.id.pasteBtn)
        downloadBtn = findViewById(R.id.downloadBtn)
        btn4k = findViewById(R.id.btn4k)
        btn1080 = findViewById(R.id.btn1080)
        btn720 = findViewById(R.id.btn720)
        btnMp3 = findViewById(R.id.btnMp3)
        updateBtn = findViewById(R.id.updateBtn)
        progressBar = findViewById(R.id.progressBar)
        statusText = findViewById(R.id.statusText)

        pasteBtn.setOnClickListener { pasteFromClipboard() }

        downloadBtn.setOnClickListener {
            when (mode) {
                "auto" -> startDownload("best", false)
                "mp3" -> startDownload("best", true)
                else -> startDownload(mode, false)
            }
        }

        btn4k.setOnClickListener { selectMode("2160") }
        btn1080.setOnClickListener { selectMode("1080") }
        btn720.setOnClickListener { selectMode("720") }
        btnMp3.setOnClickListener { selectMode("mp3") }
        updateBtn.setOnClickListener { manualUpdate() }

        setDownloadButtonsEnabled(false)
        refreshQualityUi()
        handleShareIntent(intent)
        initEngine()
    }

    // ---------- Quality selection ----------

    private fun selectMode(newMode: String) {
        // Tapping the selected quality again goes back to Auto
        mode = if (mode == newMode) "auto" else newMode
        refreshQualityUi()
        statusText.text = "Quality: ${modeLabel(mode)}"
    }

    private fun modeLabel(m: String): String = when (m) {
        "auto" -> "Auto (best up to 4K)"
        "2160" -> "4K (2160p)"
        "1080" -> "1080p HD"
        "720" -> "720p"
        else -> "MP3 Audio"
    }

    private fun refreshQualityUi() {
        val pairs = listOf("2160" to btn4k, "1080" to btn1080, "720" to btn720, "mp3" to btnMp3)
        for ((value, button) in pairs) {
            val selected = value == mode
            val bg = if (selected) R.color.accent else R.color.card_bg
            val fg = if (selected) R.color.card_bg else R.color.text_dark
            button.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(this, bg))
            button.setTextColor(ContextCompat.getColor(this, fg))
        }
    }

    // ---------- Engine ----------

    private fun initEngine() {
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    YoutubeDL.getInstance().init(applicationContext)
                    FFmpeg.getInstance().init(applicationContext)
                    // Auto update yt-dlp at startup (failure is ignored, app still works)
                    try {
                        YoutubeDL.getInstance().updateYoutubeDL(applicationContext)
                    } catch (e: Exception) {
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

    private fun manualUpdate() {
        if (!engineReady) {
            toast("Engine is still starting, please wait")
            return
        }
        setDownloadButtonsEnabled(false)
        updateBtn.isEnabled = false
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
            statusText.text = message
            updateBtn.isEnabled = true
            setDownloadButtonsEnabled(true)
        }
    }

    private fun setDownloadButtonsEnabled(enabled: Boolean) {
        downloadBtn.isEnabled = enabled
        btn4k.isEnabled = enabled
        btn1080.isEnabled = enabled
        btn720.isEnabled = enabled
        btnMp3.isEnabled = enabled
    }

    // ---------- Download ----------

    private fun startDownload(quality: String, audioOnly: Boolean) {
        if (!engineReady) {
            toast("Engine is still starting, please wait")
            return
        }
        val url = extractUrl(urlInput.text.toString())
        if (url == null) {
            toast("Please paste a valid link")
            return
        }

        val outDir = getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: filesDir
        setDownloadButtonsEnabled(false)
        progressBar.progress = 0
        statusText.text = "Downloading (${modeLabel(mode)})..."

        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runDownload(url, quality, audioOnly, outDir.absolutePath)
            }
            statusText.text = result
            setDownloadButtonsEnabled(true)
        }
    }

    private fun runDownload(url: String, quality: String, audioOnly: Boolean, outDirPath: String): String {
        return try {
            val request = YoutubeDLRequest(url)
            request.addOption("--no-playlist")
            request.addOption("--no-warnings")
            request.addOption("-o", "$outDirPath/%(title).150B [%(id)s].%(ext)s")

            if (audioOnly) {
                request.addOption("-f", "ba/b")
                request.addOption("-x")
                request.addOption("--audio-format", "mp3")
            } else {
                request.addOption("-f", buildFormat(quality))
                request.addOption("--merge-output-format", "mp4")
            }

            val response = YoutubeDL.getInstance().execute(request, null) { progress, _, _ ->
                runOnUiThread { progressBar.progress = progress.toInt() }
            }

            if (response.exitCode == 0) {
                "Done! Saved to: $outDirPath"
            } else {
                "Failed: ${response.err}"
            }
        } catch (e: Exception) {
            "Failed: ${e.message}"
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
        urlInput.setText(extractUrl(shared) ?: shared)
    }

    private fun pasteFromClipboard() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = clipboard.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString() ?: ""
        val url = extractUrl(text)
        if (url != null) {
            urlInput.setText(url)
            toast("Link detected")
        } else {
            toast("No link found in clipboard")
        }
    }

    private fun extractUrl(text: String): String? =
        Regex("""https?://\S+""").find(text)?.value

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}
