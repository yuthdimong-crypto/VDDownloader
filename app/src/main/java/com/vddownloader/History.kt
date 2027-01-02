package com.vddownloader

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject

// Remembers the files that were downloaded. They are shown on the Downloads page
object History {
    private const val PREFS = "vd_history"
    private const val KEY = "items"
    private const val LIMIT = 100

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun items(context: Context): JSONArray = JSONArray(prefs(context).getString(KEY, "[]") ?: "[]")

    private fun save(context: Context, list: JSONArray) {
        prefs(context).edit().putString(KEY, list.toString()).apply()
    }

    // Newest first. Synchronized because several downloads can finish at the same time
    @Synchronized
    fun add(context: Context, name: String, uri: Uri, mime: String, platform: String = "") {
        val old = items(context)
        val list = JSONArray()
        list.put(
            JSONObject()
                .put("name", name)
                .put("uri", uri.toString())
                .put("mime", mime)
                .put("platform", platform)
                .put("time", System.currentTimeMillis())
        )
        for (i in 0 until minOf(old.length(), LIMIT - 1)) {
            list.put(old.getJSONObject(i))
        }
        save(context, list)
    }

    @Synchronized
    fun remove(context: Context, uri: String) {
        val old = items(context)
        val list = JSONArray()
        for (i in 0 until old.length()) {
            val item = old.getJSONObject(i)
            if (item.getString("uri") != uri) list.put(item)
        }
        save(context, list)
    }

    // Only the list is cleared, the videos stay in the Gallery
    @Synchronized
    fun clear(context: Context) {
        prefs(context).edit().remove(KEY).apply()
    }

    // "Song [abc123].mp4" is shown as "Song". The saved file keeps its full name
    fun cleanName(name: String): String =
        name.substringBeforeLast('.')
            .replace(Regex("""\s*\[[^\[\]]*]$"""), "")
            .trim()
            .ifEmpty { name }

    // Opens the Completed tab
    fun show(activity: AppCompatActivity) {
        DownloadsScreen(activity, 1).show()
    }

    fun open(activity: AppCompatActivity, item: JSONObject) {
        val uri = Uri.parse(item.getString("uri"))
        try {
            activity.contentResolver.openFileDescriptor(uri, "r")?.close()
        } catch (e: Exception) {
            Toast.makeText(activity, Lang.t("This file was deleted", "file នេះត្រូវបានលុបហើយ"), Toast.LENGTH_LONG).show()
            return
        }
        try {
            val view = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, item.getString("mime"))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            activity.startActivity(view)
        } catch (e: Exception) {
            Toast.makeText(activity, Lang.t("No app can open this file", "គ្មាន app អាចបើក file នេះទេ"), Toast.LENGTH_LONG).show()
        }
    }
}
