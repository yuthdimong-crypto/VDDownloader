package com.vddownloader

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Remembers the files that were downloaded and shows them as a list
object History {
    private const val PREFS = "vd_history"
    private const val KEY = "items"
    private const val LIMIT = 100

    private fun read(context: Context): JSONArray {
        val text = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]")
        return JSONArray(text ?: "[]")
    }

    // Newest first. Synchronized because several downloads can finish at the same time
    @Synchronized
    fun add(context: Context, name: String, uri: Uri, mime: String) {
        val old = read(context)
        val list = JSONArray()
        list.put(
            JSONObject()
                .put("name", name)
                .put("uri", uri.toString())
                .put("mime", mime)
                .put("time", System.currentTimeMillis())
        )
        for (i in 0 until minOf(old.length(), LIMIT - 1)) {
            list.put(old.getJSONObject(i))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, list.toString()).apply()
    }

    fun show(activity: AppCompatActivity) {
        val list = read(activity)
        val builder = AlertDialog.Builder(activity)
            .setTitle("History")
            .setPositiveButton("Close", null)

        if (list.length() == 0) {
            builder.setMessage("No downloads yet").show()
            return
        }

        val date = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.US)
        val labels = Array(list.length()) { i ->
            val item = list.getJSONObject(i)
            "${item.getString("name")}\n${date.format(Date(item.getLong("time")))}"
        }
        builder.setItems(labels) { _, i -> open(activity, list.getJSONObject(i)) }
            // Only the list is cleared, the videos stay in the Gallery
            .setNeutralButton("Clear history") { _, _ ->
                activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().remove(KEY).apply()
            }
            .show()
    }

    private fun open(activity: AppCompatActivity, item: JSONObject) {
        val uri = Uri.parse(item.getString("uri"))
        try {
            activity.contentResolver.openFileDescriptor(uri, "r")?.close()
        } catch (e: Exception) {
            Toast.makeText(activity, "This file was deleted", Toast.LENGTH_LONG).show()
            return
        }
        try {
            val view = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, item.getString("mime"))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            activity.startActivity(view)
        } catch (e: Exception) {
            Toast.makeText(activity, "No app can open this file", Toast.LENGTH_LONG).show()
        }
    }
}
