package com.flori.lockshuffle

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.MediaStore
import android.provider.Settings
import android.util.LruCache
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.util.concurrent.Executors
import kotlin.concurrent.thread

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var toggle: Button
    private lateinit var hint: TextView
    private lateinit var grid: GridView
    private var photos: List<File> = emptyList()

    private val dp by lazy { resources.displayMetrics.density }
    private val thumbs = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val pool = Executors.newFixedThreadPool(2)
    private var cellW = 0
    private var cellH = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        actionBar?.hide()

        val pad = (20 * dp).toInt()
        val gap = (8 * dp).toInt()
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        root.addView(TextView(this).apply {
            text = "Lock Shuffle"
            textSize = 26f
            setPadding(0, gap, 0, 0)
        })
        status = TextView(this).apply {
            textSize = 15f
            setPadding(0, gap / 2, 0, gap)
        }
        root.addView(status)

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(button("Add photos", weight = 1f) { pickPhotos() })
        toggle = button("Turn on", weight = 1f) { toggleShuffle() }
        row.addView(toggle)
        root.addView(row)

        hint = TextView(this).apply {
            text = "Tap a photo to adjust how it fits."
            textSize = 14f
            setPadding(0, gap, 0, gap)
        }
        root.addView(hint)

        // Thumbnails are shaped like your lock screen and show each photo's framing.
        val (sw, sh) = Shuffler.screenSize(this)
        cellW = (resources.displayMetrics.widthPixels - 2 * pad - 2 * gap) / 3
        cellH = cellW * sh / sw
        grid = GridView(this).apply {
            numColumns = 3
            horizontalSpacing = gap
            verticalSpacing = gap
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            adapter = PhotoAdapter()
            setOnItemClickListener { _, _, pos, _ ->
                startActivity(
                    Intent(this@MainActivity, AdjustActivity::class.java)
                        .putExtra(AdjustActivity.EXTRA_NAME, photos[pos].name)
                )
            }
        }
        root.addView(grid, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        val more = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        more.addView(small("Change now") { changeNow() })
        more.addView(small("Battery") { askBatteryExemption() })
        more.addView(small("Remove all") { confirmRemoveAll() })
        root.addView(more)

        root.padForSystemBars(pad)
        setContentView(root)
        askNotificationPermission()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun button(label: String, weight: Float, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight)
    }

    private fun small(label: String, onClick: () -> Unit) =
        Button(this, null, android.R.attr.borderlessButtonStyle).apply {
            text = label
            isAllCaps = false
            textSize = 14f
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

    private fun refresh() {
        photos = Shuffler.photos(this)
        val count = photos.size
        val on = Shuffler.isEnabled(this)
        status.text = buildString {
            append(
                when (count) {
                    0 -> "No photos yet. Tap Add photos to pick some from your gallery."
                    1 -> "1 photo. Add more to shuffle between them."
                    else -> "$count photos, shown in shuffled order."
                }
            )
            append("\n")
            append(if (on) "On: a new photo each time you turn on your phone." else "Off.")
        }
        toggle.text = if (on) "Turn off" else "Turn on"
        hint.visibility = if (count > 0) View.VISIBLE else View.GONE
        (grid.adapter as BaseAdapter).notifyDataSetChanged()
    }

    private inner class PhotoAdapter : BaseAdapter() {
        override fun getCount() = photos.size
        override fun getItem(pos: Int) = photos[pos]
        override fun getItemId(pos: Int) = photos[pos].name.hashCode().toLong()

        override fun getView(pos: Int, convertView: View?, parent: ViewGroup): View {
            val iv = (convertView as? ImageView) ?: ImageView(this@MainActivity).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                layoutParams = AbsListView.LayoutParams(AbsListView.LayoutParams.MATCH_PARENT, cellH)
                background = GradientDrawable().apply {
                    cornerRadius = 12 * dp
                    setColor(Color.argb(40, 128, 128, 128))
                }
                outlineProvider = ViewOutlineProvider.BACKGROUND
                clipToOutline = true
            }
            val name = photos[pos].name
            iv.contentDescription = "Photo ${pos + 1}, tap to adjust"
            val key = name + "|" + (Shuffler.crop(this@MainActivity, name) ?: "")
            iv.tag = key
            val cached = thumbs.get(key)
            if (cached != null) {
                iv.setImageBitmap(cached)
            } else {
                iv.setImageDrawable(null)
                pool.execute {
                    val bmp = try {
                        Shuffler.render(this@MainActivity, name, cellW, cellH)
                    } catch (e: Exception) {
                        null
                    }
                    if (bmp != null) {
                        thumbs.put(key, bmp)
                        runOnUiThread { if (iv.tag == key) iv.setImageBitmap(bmp) }
                    }
                }
            }
            return iv
        }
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
                toast("Added $added photos. Tap one to adjust it.")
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
                thumbs.evictAll()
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
