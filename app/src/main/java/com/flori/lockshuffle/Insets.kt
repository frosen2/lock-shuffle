package com.flori.lockshuffle

import android.os.Build
import android.view.View
import android.view.WindowInsets

/** Keeps content clear of the status bar and navigation bar (newer Android draws apps edge to edge). */
fun View.padForSystemBars(extra: Int) {
    setOnApplyWindowInsetsListener { v, insets ->
        if (Build.VERSION.SDK_INT >= 30) {
            val b = insets.getInsets(WindowInsets.Type.systemBars())
            v.setPadding(b.left + extra, b.top + extra, b.right + extra, b.bottom + extra)
        } else {
            @Suppress("DEPRECATION")
            v.setPadding(
                insets.systemWindowInsetLeft + extra, insets.systemWindowInsetTop + extra,
                insets.systemWindowInsetRight + extra, insets.systemWindowInsetBottom + extra
            )
        }
        insets
    }
    setPadding(extra, extra, extra, extra)
}
