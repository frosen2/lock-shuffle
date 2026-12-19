package com.flori.lockshuffle

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Log
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Keeps its own copies of the photos you add (so they keep working even if you delete them from
 * your gallery) and sets a random one as the lock screen wallpaper.
 */
object Shuffler {
    private const val PREFS = "lockshuffle"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_LAST = "last"
    private const val TAG = "LockShuffle"

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun dir(c: Context) = File(c.filesDir, "photos").apply { mkdirs() }

    fun isEnabled(c: Context) = prefs(c).getBoolean(KEY_ENABLED, false)
    fun setEnabled(c: Context, on: Boolean) = prefs(c).edit().putBoolean(KEY_ENABLED, on).apply()

    fun photos(c: Context): List<File> =
        dir(c).listFiles()?.filter { it.isFile }?.sortedBy { it.name } ?: emptyList()

    /** Copies the chosen photos into the app. Returns how many were added. */
    fun addPhotos(c: Context, uris: List<Uri>): Int {
        var added = 0
        for (uri in uris) {
            try {
                val out = File(dir(c), "${System.currentTimeMillis()}_$added.img")
                c.contentResolver.openInputStream(uri)?.use { input ->
                    out.outputStream().use { input.copyTo(it) }
                    added++
                }
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't add $uri", e)
            }
        }
        return added
    }

    fun removeAll(c: Context) {
        dir(c).listFiles()?.forEach { it.delete() }
        prefs(c).edit().remove(KEY_LAST).apply()
    }

    /** Sets a random photo (never the same one twice in a row) on the lock screen. Returns true on success. */
    fun showNext(c: Context): Boolean {
        val all = photos(c)
        if (all.isEmpty()) return false

        val last = prefs(c).getString(KEY_LAST, null)
        val choices = if (all.size > 1) all.filter { it.name != last } else all
        val pick = choices.random()

        return try {
            val bitmap = decodeForScreen(c, pick)
            WallpaperManager.getInstance(c)
                .setBitmap(bitmap, null, true, WallpaperManager.FLAG_LOCK)
            bitmap.recycle()
            prefs(c).edit().putString(KEY_LAST, pick.name).apply()
            true
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't set wallpaper from $pick", e)
            false
        }
    }

    /** Loads a photo at about screen size (so big camera photos don't use lots of memory), keeping its rotation. */
    private fun decodeForScreen(c: Context, file: File): Bitmap {
        val dm = c.resources.displayMetrics
        val screenLong = max(dm.widthPixels, dm.heightPixels)
        val screenShort = min(dm.widthPixels, dm.heightPixels)
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
            val w = info.size.width
            val h = info.size.height
            val portrait = h >= w
            val targetW = if (portrait) screenShort else screenLong
            val targetH = if (portrait) screenLong else screenShort
            // Scale so the photo still covers the whole screen, but never enlarge it.
            val scale = min(1.0, max(targetW.toDouble() / w, targetH.toDouble() / h))
            decoder.setTargetSize((w * scale).roundToInt().coerceAtLeast(1), (h * scale).roundToInt().coerceAtLeast(1))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }
}
