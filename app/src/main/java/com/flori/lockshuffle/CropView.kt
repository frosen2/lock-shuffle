package com.flori.lockshuffle

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import kotlin.math.max

/** Shows a photo behind a lock-screen-shaped box. Pinch to zoom, drag to move. */
class CropView(ctx: Context) : View(ctx) {

    var bitmap: Bitmap? = null
        private set
    private var aspect = 9f / 20f
    private var startCrop: Shuffler.Crop? = null

    private val frame = RectF()
    private var s = 1f
    private var tx = 0f
    private var ty = 0f
    private var minS = 1f

    private val density = resources.displayMetrics.density
    private val photoPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val dim = Paint().apply { color = 0xB3000000.toInt() }
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
        strokeWidth = 2 * density
    }
    private val clock = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x99FFFFFF.toInt()
        textAlign = Paint.Align.CENTER
    }
    private val m = Matrix()

    fun setImage(b: Bitmap, aspect: Float, crop: Shuffler.Crop?) {
        bitmap = b
        this.aspect = aspect
        startCrop = crop
        place()
    }

    fun reset() {
        startCrop = null
        place()
    }

    /** The framing the person chose, as fractions of the photo. */
    fun currentCrop(): Shuffler.Crop? {
        val b = bitmap ?: return null
        val w = b.width * s
        val h = b.height * s
        return Shuffler.Crop(
            (frame.left - tx) / w, (frame.top - ty) / h,
            (frame.right - tx) / w, (frame.bottom - ty) / h
        )
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val keep = currentCrop()
        if (keep != null && oldw > 0) startCrop = keep
        place()
    }

    private fun place() {
        val b = bitmap ?: return
        if (width == 0 || height == 0) return
        val pad = 24 * density
        val availW = width - 2 * pad
        val availH = height - 2 * pad
        var fw = availW
        var fh = fw / aspect
        if (fh > availH) {
            fh = availH; fw = fh * aspect
        }
        frame.set((width - fw) / 2, (height - fh) / 2, (width + fw) / 2, (height + fh) / 2)
        minS = max(fw / b.width, fh / b.height)

        val c = startCrop ?: Shuffler.defaultCrop(b.width, b.height, aspect)
        s = max(minS, fw / ((c.r - c.l) * b.width))
        tx = frame.left - c.l * b.width * s
        ty = frame.top - c.t * b.height * s
        clamp()
        invalidate()
    }

    private fun clamp() {
        val b = bitmap ?: return
        s = s.coerceIn(minS, minS * 8)
        val w = b.width * s
        val h = b.height * s
        tx = between(tx, frame.right - w, frame.left)
        ty = between(ty, frame.bottom - h, frame.top)
    }

    private fun between(v: Float, lo: Float, hi: Float) = if (lo > hi) lo else v.coerceIn(lo, hi)

    private val scaler = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            val ns = (s * d.scaleFactor).coerceIn(minS, minS * 8)
            val f = ns / s
            tx = d.focusX - (d.focusX - tx) * f
            ty = d.focusY - (d.focusY - ty) * f
            s = ns
            clamp()
            invalidate()
            return true
        }
    })

    private val mover = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            tx -= dx
            ty -= dy
            clamp()
            invalidate()
            return true
        }
    })

    override fun onTouchEvent(e: MotionEvent): Boolean {
        scaler.onTouchEvent(e)
        if (!scaler.isInProgress) mover.onTouchEvent(e)
        return true
    }

    override fun onDraw(canvas: Canvas) {
        val b = bitmap ?: return
        m.reset()
        m.postScale(s, s)
        m.postTranslate(tx, ty)
        canvas.drawBitmap(b, m, photoPaint)

        // Darken everything outside the lock screen box.
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawRect(0f, 0f, w, frame.top, dim)
        canvas.drawRect(0f, frame.bottom, w, h, dim)
        canvas.drawRect(0f, frame.top, frame.left, frame.bottom, dim)
        canvas.drawRect(frame.right, frame.top, w, frame.bottom, dim)
        canvas.drawRect(frame, border)

        // A faint clock as a guide for where the lock screen clock sits.
        clock.textSize = frame.width() * 0.2f
        canvas.drawText("12:30", frame.centerX(), frame.top + frame.height() * 0.2f, clock)
    }
}
