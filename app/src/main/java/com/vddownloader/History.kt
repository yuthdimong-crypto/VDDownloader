package com.vddownloader

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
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

    private fun colored(text: String, color: Int) = SpannableString(text).apply {
        setSpan(ForegroundColorSpan(color), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    fun show(activity: AppCompatActivity) {
        val list = read(activity)
        val builder = AlertDialog.Builder(activity)
            .setTitle(colored(Lang.t("History", "ប្រវត្តិ"), ContextCompat.getColor(activity, R.color.accent)))
            .setPositiveButton(Lang.t("Close", "បិទ"), null)

        if (list.length() == 0) {
            builder.setMessage(Lang.t("No downloads yet", "មិនទាន់មានការទាញយកទេ")).show()
            return
        }

        val date = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.US)
        // Lighter green in dark mode so it stays easy to read
        val night = activity.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val green = Color.parseColor(if (night) "#66BB6A" else "#2E7D32")
        val labels = Array<CharSequence>(list.length()) { i ->
            val item = list.getJSONObject(i)
            colored("${item.getString("name")}\n${date.format(Date(item.getLong("time")))}", green)
        }
        builder.setItems(labels) { _, i -> open(activity, list.getJSONObject(i)) }
            // Only the list is cleared, the videos stay in the Gallery
            .setNeutralButton(Lang.t("Clear history", "លុបប្រវត្តិ")) { _, _ ->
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
