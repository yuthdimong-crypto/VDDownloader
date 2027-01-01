package com.vddownloader

import java.io.File
import java.net.HttpURLConnection
import java.net.URL

// Saves the picture of a Pinterest image pin, which yt-dlp cannot do
object PinterestImage {
    private const val AGENT = "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36"

    fun matches(url: String): Boolean {
        val host = runCatching { URL(url).host.lowercase() }.getOrDefault("")
        return host == "pin.it" || Regex("""(^|\.)pinterest\.[a-z.]+$""").containsMatchIn(host)
    }

    // What the pin page says: its address, title and picture
    class Pin(val address: String, val title: String, val picture: String)

    // Returns null when the page has no Pinterest picture
    fun read(url: String): Pin? = try {
        val page = open(url)
        val html = page.inputStream.bufferedReader().use { it.readText() }
        val finalUrl = page.url.toString()
        page.disconnect()

        // Only pictures from Pinterest's own image server are accepted
        val picture = meta(html, "og:image")?.takeIf {
            it.startsWith("https://") && URL(it).host.endsWith("pinimg.com")
        }
        picture?.let { Pin(finalUrl, meta(html, "og:title") ?: "Pinterest image", it) }
    } catch (e: Exception) {
        null
    }

    // Returns the saved file, or null when the picture could not be read
    fun download(url: String, dir: File): File? = try {
        read(url)?.let { pin ->
            // The full size picture is tried first, then the one shown on the page
            val full = pin.picture.replace(Regex("""/\d+x/"""), "/originals/")
            val id = Regex("""/pin/(?:[^/?]*--)?(\d+)""").find(pin.address)?.groupValues?.get(1)
                ?: System.currentTimeMillis().toString()
            val title = pin.title
                .replace(Regex("""[\\/:*?"<>|\r\n\t]"""), " ")
                .trim()
                .take(60)
                .ifEmpty { "Pinterest image" }

            dir.mkdirs()
            save(full, dir, "$title [$id]") ?: save(pin.picture, dir, "$title [$id]")
        }
    } catch (e: Exception) {
        null
    }

    private fun open(url: String): HttpURLConnection {
        val connection = URL(url.replaceFirst("http://", "https://")).openConnection() as HttpURLConnection
        connection.setRequestProperty("User-Agent", AGENT)
        connection.connectTimeout = 15000
        connection.readTimeout = 30000
        return connection
    }

    private fun save(address: String, dir: File, name: String): File? {
        val connection = open(address)
        return try {
            if (connection.responseCode != 200) {
                null
            } else {
                val ext = address.substringBefore('?').substringAfterLast('.', "jpg").lowercase()
                val file = File(dir, "$name.$ext")
                connection.inputStream.use { input -> file.outputStream().use { input.copyTo(it) } }
                file
            }
        } finally {
            connection.disconnect()
        }
    }

    // Reads <meta property="og:..." content="..."> in either order of the two parts
    private fun meta(html: String, key: String): String? {
        val tag = Regex("""<meta[^>]*(?:property|name)="$key"[^>]*>""").find(html)?.value
            ?: return null
        val value = Regex("""content="([^"]*)"""").find(tag)?.groupValues?.get(1) ?: return null
        return value.replace("&quot;", "\"").replace("&#39;", "'")
            .replace("&#x27;", "'").replace("&amp;", "&")
    }
}
