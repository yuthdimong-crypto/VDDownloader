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

    // Runs on a background thread (called from Disp
