package com.vddownloader

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.TextView

// English or Khmer, chosen in Settings
object Lang {
    var khmer = false
        private set

    fun load(context: Context) {
        khmer = context.getSharedPreferences("vd_settings", Context.MODE_PRIVATE)
            .getString("language", "en") == "km"
    }

    // For text built in code: give both languages
    fun t(en: String, km: String): String = if (khmer) km else en

    // For fixed text: looked up in the list below, unknown text stays English
    fun tr(en: String): String = if (khmer) words[en] ?: en else en

    // Translates the fixed text of the screen layout
    fun apply(view: View) {
        if (!khmer) return
        if (view is TextView) {
            words[view.text.toString()]?.let { view.text = it }
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) apply(view.getChildAt(i))
        }
    }

    private val words = mapOf(
        "⚙ Settings" to "⚙ ការកំណត់",
        "All-in-One Video Downloader" to "កម្មវិធីទាញយកវីដេអូគ្រប់ក្នុងតែមួយ",
        "Download videos, audio, and reels in HD up to 4K, 1080p, 720p. Fast, free, and no watermark." to
            "ទាញយកវីដេអូ សំឡេង និង reels កម្រិត HD រហូតដល់ 4K, 1080p, 720p។ លឿន ឥតគិតថ្លៃ និងគ្មាន watermark។",
        "Detect Link from Clipboard" to "រក Link ពី Clipboard",
        "Select Quality" to "ជ្រើសរើសគុណភាព",
        "4K\nDownload" to "4K\nទាញយក",
        "1080p HD\nDownload" to "1080p HD\nទាញយក",
        "720p\nDownload" to "720p\nទាញយក",
        "Supported Platforms" to "វេទិកាដែលគាំទ្រ",
        "TikTok, Instagram, X (Twitter), Facebook, YouTube, Vimeo, Pinterest, rednote, Bilibili, Weibo, and more" to
            "TikTok, Instagram, X (Twitter), Facebook, YouTube, Vimeo, Pinterest, rednote, Bilibili, Weibo, និងច្រើនទៀត",
        "Failed: Cancelled" to "បានបោះបង់",
        "Failed: no file was created" to "បរាជ័យ៖ គ្មាន file ត្រូវបានបង្កើត",
        "Failed: Android 10 or newer is needed to save to Gallery" to
            "បរាជ័យ៖ ត្រូវការ Android 10 ឡើងទៅ ដើម្បីរក្សាទុកក្នុង Gallery",
        "Failed: could not save to Gallery" to "បរាជ័យ៖ មិនអាចរក្សាទុកក្នុង Gallery",
        "Failed: This X post has no public video" to "បរាជ័យ៖ post X នេះគ្មានវីដេអូសាធារណៈ",
        "Failed: TikTok photo posts are not supported" to "បរាជ័យ៖ មិនគាំទ្ររូបភាព TikTok",
        "Failed: Kuaishou is not supported yet" to "បរាជ័យ៖ មិនទាន់គាំទ្រ Kuaishou",
        "Failed: Douyin is not supported yet" to "បរាជ័យ៖ មិនទាន់គាំទ្រ Douyin"
    )
}
