package com.flori.lockshuffle

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.MediaStore
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.concurrent.thread

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var toggle: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val pad = (24 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 2, pad, pad)
            gravity = Gravity.CENTER_HORIZONTAL
        }

        root.addView(TextView(this).apply {
            text = "Lock Shuffle"
            textSize = 28f
        })
        status = TextView(this).apply {
            textSize = 16f
            setPadding(0, pad / 2, 0, pad)
        }
        root.addView(status)

        root.addView(button("Add photos") { pickPhotos() })
        toggle = button("Turn on") { toggleShuffle() }
        root.addView(toggle)
        root.addView(button("Change lock screen now") { changeNow() })
        root.addView(button("Keep it running (battery setting)") { askBatteryExemption() })
        root.addView(button("Remove all photos") { confirmRemoveAll() })

        setContentView(root)
        askNotificationPermission()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = (8 * resources.displayMetrics.density).toInt() }
    }

    private fun refresh() {
        val count = Shuffler.photos(this).size
        val on = Shuffler.isEnabled(this)
        status.text = buildString {
            append(
                when (count) {
                    0 -> "No photos yet. Tap Add photos to pick some from your gallery."
                    1 -> "1 photo added. Add more to switch between them."
                    else -> "$count photos added."
                }
            )
            append("\n")
            append(if (on) "On: you'll see a new photo each time you turn on your phone." else "Off.")
        }
        toggle.text = if (on) "Turn off" else "Turn on"
    }

    /** Opens the phone's photo picker so you can choose several photos at once. */
    private fun pickPhotos() {
        val intent = if (Build.VERSION.SDK_INT >= 33) {
            Intent(MediaStore.ACTION_PICK_IMAGES).apply {
                putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, MediaStore.getPickImagesMaxLimit())
            }
        } else {
            Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                type = "image/*"
                addCategory(Intent.CATEGORY_OPENABLE)
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            }
        }
        startActivityForResult(intent, REQ_PHOTOS)
    }

    @Deprecated("Plain Activity result API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_PHOTOS || resultCode != RESULT_OK || data == null) return

        val uris = mutableListOf<Uri>()
        data.clipData?.let { clip -> for (i in 0 until clip.itemCount) uris += clip.getItemAt(i).uri }
        if (uris.isEmpty()) data.data?.let { uris += it }
        if (uris.isEmpty()) return

        toast("Adding ${uris.size} photos…")
        thread {
            val added = Shuffler.addPhotos(applicationContext, uris)
            runOnUiThread {
                toast("Added $added photos")
                refresh()
            }
        }
    }

    private fun toggleShuffle() {
        if (Shuffler.isEnabled(this)) {
            Shuffler.setEnabled(this, false)
            ShuffleService.stop(this)
        } else {
            if (Shuffler.photos(this).isEmpty()) {
                toast("Add some photos first")
                return
            }
            Shuffler.setEnabled(this, true)
            ShuffleService.start(this)
        }
        refresh()
    }

    private fun changeNow() {
        thread {
            val ok = Shuffler.showNext(applicationContext)
            runOnUiThread {
                toast(if (ok) "Lock screen changed. Lock your phone to see it." else "Add some photos first")
            }
        }
    }

    private fun confirmRemoveAll() {
        AlertDialog.Builder(this)
            .setMessage("Remove all photos from Lock Shuffle? The photos in your gallery aren't touched.")
            .setPositiveButton("Remove") { _, _ ->
                Shuffler.removeAll(this)
                if (Shuffler.isEnabled(this)) {
                    Shuffler.setEnabled(this, false)
                    ShuffleService.stop(this)
                }
                refresh()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    @SuppressLint("BatteryLife")
    private fun askBatteryExemption() {
        val pm = getSystemService(PowerManager::class.java)
        if (pm.isIgnoringBatteryOptimizations(packageName)) {
            toast("Already set. Lock Shuffle can keep running.")
            return
        }
        startActivity(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
        )
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFY)
        }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    companion object {
        private const val REQ_PHOTOS = 1
        private const val REQ_NOTIFY = 2
    }
}
