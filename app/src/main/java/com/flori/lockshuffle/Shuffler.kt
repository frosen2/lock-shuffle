package com.flori.lockshuffle

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import java.io.File
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Keeps its own copies of the photos you add, remembers how each one is framed,
 * and puts them on the lock screen in shuffled order.
 */
object Shuffler {
    private const val PREFS = "lockshuffle"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_LAST = "last"
    private const val KEY_QUEUE = "queue"
    private const val TAG = "LockShuffle"
    private const val MAX_DECODE = 4096

    /** The part of a photo that shows, as fractions (0..1) of its width and height. */
    data class Crop(val l: Float, val t: Float, val r: Float, val b: Float) {
        override fun toString() = "$l,$t,$r,$b"
    }

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun dir(c: Context) = File(c.filesDir, "photos").apply { mkdirs() }

    fun isEnabled(c: Context) = prefs(c).getBoolean(KEY_ENABLED, false)
    fun setEnabled(c: Context, on: Boolean) = prefs(c).edit().putBoolean(KEY_ENABLED, on).apply()

    fun photos(c: Context): List<File> =
        dir(c).listFiles()?.filter { it.isFile }?.sortedBy { it.name } ?: emptyList()

    fun file(c: Context, name: String) = File(dir(c), name)

    // ---- Framing for each photo ----

    fun crop(c: Context, name: String): Crop? =
        prefs(c).getString("crop_$name", null)?.split(",")?.mapNotNull { it.toFloatOrNull() }
            ?.takeIf { it.size == 4 }?.let { Crop(it[0], it[1], it[2], it[3]) }

    fun setCrop(c: Context, name: String, crop: Crop?) {
        val e = prefs(c).edit()
        if (crop == null) e.remove("crop_$name") else e.putString("crop_$name", crop.toString())
        e.apply()
    }

    /** Centered framing that fills the screen, used until you adjust a photo. */
    fun defaultCrop(imgW: Int, imgH: Int, aspect: Float): Crop {
        val ia = imgW.toFloat() / imgH
        return if (ia > aspect) {
            val f = aspect / ia
            Crop((1 - f) / 2, 0f, (1 + f) / 2, 1f)
        } else {
            val f = ia / aspect
            Crop(0f, (1 - f) / 2, 1f, (1 + f) / 2)
        }
    }

    /** Full screen size in pixels, portrait (width, height). */
    fun screenSize(c: Context): Pair<Int, Int> {
        val wm = c.getSystemService(WindowManager::class.java)
        val (w, h) = if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.maximumWindowMetrics.bounds
            b.width() to b.height()
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            dm.widthPixels to dm.heightPixels
        }
        return min(w, h) to max(w, h)
    }

    // ---- Adding and removing ----

    /** Copies the chosen photos into the app and slots them into the shuffle. Returns how many were added. */
    fun addPhotos(c: Context, uris: List<Uri>): Int {
        val added = mutableListOf<String>()
        for ((i, uri) in uris.withIndex()) {
            try {
                val out = File(dir(c), "${System.currentTimeMillis()}_$i.img")
                c.contentResolver.openInputStream(uri)?.use { input ->
                    out.outputStream().use { input.copyTo(it) }
                    added += out.name
                }
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't add $uri", e)
            }
        }
        if (added.isNotEmpty()) {
            val queue = readQueue(c).toMutableList()
            for (name in added) queue.add((0..queue.size).random(), name)
            prefs(c).edit().putString(KEY_QUEUE, queue.joinToString("\n")).apply()
        }
        return added.size
    }

    fun removePhoto(c: Context, name: String) {
        file(c, name).delete()
        setCrop(c, name, null)
    }

    fun removeAll(c: Context) {
        for (f in photos(c)) removePhoto(c, f.name)
        prefs(c).edit().remove(KEY_LAST).remove(KEY_QUEUE).apply()
    }

    // ---- Shuffle ----

    private fun readQueue(c: Context) =
        prefs(c).getString(KEY_QUEUE, "")!!.split("\n").filter { it.isNotEmpty() }

    /**
     * Goes through every photo once in random order, then reshuffles.
     * Never shows the same photo twice in a row.
     */
    fun showNext(c: Context): Boolean {
        val names = photos(c).map { it.name }
        if (names.isEmpty()) return false
        val existing = names.toSet()
        val last = prefs(c).getString(KEY_LAST, null)

        val queue = readQueue(c).filter { it in existing }.toMutableList()
        if (queue.isEmpty()) {
            queue += names.shuffled()
            if (queue.size > 1 && queue[0] == last) queue.add(queue.removeAt(0))
        }
        val pick = queue.removeAt(0)

        return try {
            val (sw, sh) = screenSize(c)
            val bitmap = render(c, pick, sw, sh)
            WallpaperManager.getInstance(c).setBitmap(bitmap, null, true, WallpaperManager.FLAG_LOCK)
            bitmap.recycle()
            prefs(c).edit()
                .putString(KEY_LAST, pick)
                .putString(KEY_QUEUE, queue.joinToString("\n"))
                .apply()
            true
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't set wallpaper from $pick", e)
            false
        }
    }

    // ---- Drawing ----

    /** Decodes a photo (rotated the right way) with its longer side at least [needed] pixels where possible. */
    fun decodeSampled(file: File, needed: Int): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
            val long = max(info.size.width, info.size.height)
            var sample = max(1, long / max(1, needed))
            sample = max(sample, ceil(long.toDouble() / MAX_DECODE).toInt())
            decoder.setTargetSampleSize(sample)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }

    /** Draws the framed part of a photo at exactly outW x outH. */
    fun render(c: Context, name: String, outW: Int, outH: Int): Bitmap {
        val saved = crop(c, name)
        val needed = if (saved != null) {
            max(outW / (saved.r - saved.l), outH / (saved.b - saved.t)).roundToInt()
        } else {
            max(outW, outH) * 2
        }
        val src = decodeSampled(file(c, name), needed)
        val outAspect = outW.toFloat() / outH
        val cr = saved ?: defaultCrop(src.width, src.height, outAspect)

        var l = cr.l * src.width
        var t = cr.t * src.height
        var r = cr.r * src.width
        var b = cr.b * src.height
        // If the screen shape changed since the photo was framed, trim around the center so nothing stretches.
        val w = r - l
        val h = b - t
        if (w / h > outAspect) {
            val nw = h * outAspect; l += (w - nw) / 2; r = l + nw
        } else {
            val nh = w / outAspect; t += (h - nh) / 2; b = t + nh
        }

        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(
            src,
            Rect(l.roundToInt(), t.roundToInt(), r.roundToInt(), b.roundToInt()),
            Rect(0, 0, outW, outH),
            Paint(Paint.FILTER_BITMAP_FLAG)
        )
        src.recycle()
        return out
    }
}
