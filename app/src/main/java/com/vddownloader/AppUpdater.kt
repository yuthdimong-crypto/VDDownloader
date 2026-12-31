package com.vddownloader

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

// Checks GitHub Releases for a newer APK, downloads it and opens the installer
object AppUpdater {
    private const val REPO = "yuthdimong-crypto/VDDownloader"

    fun addButton(activity: AppCompatActivity, container: LinearLayout) {
        val button = Button(activity).apply { text = Lang.t("Check for update", "ពិនិត្យកំណែថ្មី") }
        button.setOnClickListener { check(activity, button) }
        container.addView(button)
    }

    // Calls onFound only when GitHub has a newer version
    fun findNewer(activity: AppCompatActivity, onFound: (String) -> Unit) {
        activity.lifecycleScope.launch {
            try {
                val tag = withContext(Dispatchers.IO) { fetchLatest() }.getString("tag_name")
                val name = activity.packageManager
                    .getPackageInfo(activity.packageName, 0).versionName ?: ""
                val current = versionNumber(name)
                if (versionNumber(tag) > current) onFound(tag)
            } catch (e: Exception) {
                // No internet: show no pill
            }
        }
    }

    // Turns "v2.0.5" into 2000005, so the whole version is compared, not only the last number
    private fun versionNumber(version: String): Int =
        version.removePrefix("v").split('.')
            .fold(0) { total, part -> total * 1000 + (part.toIntOrNull() ?: 0) }

    private fun check(activity: AppCompatActivity, button: Button) {
        button.isEnabled = false
        button.text = Lang.t("Checking...", "កំពុងពិនិត្យ...")
        activity.lifecycleScope.launch {
            try {
                val json = withContext(Dispatchers.IO) { fetchLatest() }
                val tag = json.getString("tag_name")
                val latest = versionNumber(tag)
                val name = activity.packageManager
                    .getPackageInfo(activity.packageName, 0).versionName ?: ""
                val current = versionNumber(name)

                if (latest > current) {
                    val url = json.getJSONArray("assets")
                        .getJSONObject(0).getString("browser_download_url")
                    AlertDialog.Builder(activity)
                        .setTitle(Lang.t("New version $tag", "កំណែថ្មី $tag"))
                        .setMessage(Lang.t("Download and install now?", "ទាញយក ហើយដំឡើងឥឡូវនេះ?"))
                        .setPositiveButton(Lang.t("Update", "Update")) { _, _ -> download(activity, url, tag) }
                        .setNegativeButton(Lang.t("Later", "ពេលក្រោយ"), null)
                        .show()
                } else {
                    toast(activity, Lang.t("You have the latest version", "អ្នកមានកំណែថ្មីបំផុតហើយ"))
                }
            } catch (e: Exception) {
                toast(activity, Lang.t("Update check failed", "ពិនិត្យកំណែថ្មីមិនបាន"))
            } finally {
                button.isEnabled = true
                button.text = Lang.t("Check for update", "ពិនិត្យកំណែថ្មី")
            }
        }
    }

    private fun fetchLatest(): JSONObject {
        val address = "https://api.github.com/repos/$REPO/releases/latest"
        val connection = URL(address).openConnection() as HttpURLConnection
        connection.connectTimeout = 15000
        connection.readTimeout = 15000
        try {
            return JSONObject(connection.inputStream.bufferedReader().readText())
        } finally {
            connection.disconnect()
        }
    }

    private fun download(activity: AppCompatActivity, url: String, tag: String) {
        val manager = activity.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val request = DownloadManager.Request(Uri.parse(url))
            .setTitle("VD Downloader $tag")
            .setMimeType("application/vnd.android.package-archive")
            .setNotificationVisibility(
                DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
            )
            .setDestinationInExternalFilesDir(
                activity, Environment.DIRECTORY_DOWNLOADS, "VDDownloader-$tag.apk"
            )
        val id = manager.enqueue(request)
        toast(activity, Lang.t("Downloading update...", "កំពុងទាញយកកំណែថ្មី..."))

        activity.lifecycleScope.launch {
            while (true) {
                delay(1000)
                var status = DownloadManager.STATUS_FAILED
                manager.query(DownloadManager.Query().setFilterById(id))?.use { c ->
                    if (c.moveToFirst()) {
                        status = c.getInt(
                            c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
                        )
                    }
                }
                if (status == DownloadManager.STATUS_SUCCESSFUL) {
                    install(activity, manager, id)
                    break
                }
                if (status == DownloadManager.STATUS_FAILED) {
                    toast(activity, Lang.t("Update download failed", "ទាញយកកំណែថ្មីមិនបាន"))
                    break
                }
            }
        }
    }

    private fun install(activity: AppCompatActivity, manager: DownloadManager, id: Long) {
        val uri = manager.getUriForDownloadedFile(id) ?: return
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        activity.startActivity(intent)
    }

    private fun toast(context: Context, message: String) {
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }
}
