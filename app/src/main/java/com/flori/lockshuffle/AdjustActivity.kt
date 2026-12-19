package com.flori.lockshuffle

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.concurrent.thread

/** Lets you zoom and move one photo so it's framed the way you want on the lock screen. */
class AdjustActivity : Activity() {

    private lateinit var cropView: CropView
    private lateinit var name: String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        name = intent.getStringExtra(EXTRA_NAME) ?: run { finish(); return }

        val pad = (12 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }
        root.addView(TextView(this).apply {
            text = "Pinch to zoom and drag to move. The box is your lock screen."
            setTextColor(Color.WHITE)
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(pad, pad, pad, 0)
        })
        cropView = CropView(this)
        root.addView(cropView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(button("Remove") { confirmRemove() })
        row.addView(button("Reset") { cropView.reset() })
        row.addView(button("Save") { save() })
        root.addView(row)

        root.padForSystemBars(pad)
        setContentView(root)

        val (sw, sh) = Shuffler.screenSize(this)
        thread {
            val bmp = try {
                Shuffler.decodeSampled(Shuffler.file(this, name), 2400)
            } catch (e: Exception) {
                null
            }
            runOnUiThread {
                if (bmp == null) {
                    Toast.makeText(this, "Couldn't open this photo", Toast.LENGTH_LONG).show()
                    finish()
                } else {
                    cropView.setImage(bmp, sw.toFloat() / sh, Shuffler.crop(this, name))
                }
            }
        }
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    }

    private fun save() {
        val crop = cropView.currentCrop() ?: return
        Shuffler.setCrop(this, name, crop)
        Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun confirmRemove() {
        AlertDialog.Builder(this)
            .setMessage("Remove this photo from Lock Shuffle? It stays in your gallery.")
            .setPositiveButton("Remove") { _, _ ->
                Shuffler.removePhoto(this, name)
                finish()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    companion object {
        const val EXTRA_NAME = "name"
    }
}
