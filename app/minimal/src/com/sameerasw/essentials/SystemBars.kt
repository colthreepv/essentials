package com.sameerasw.essentials

import android.app.Activity
import android.content.res.Configuration
import android.os.Build
import android.util.TypedValue
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController

/** Adds system-bar, cutout and keyboard clearance to the view's original padding. */
@Suppress("DEPRECATION")
fun View.applySystemBarInsets() {
    fun configureBars() {
        val activity = context as Activity
        val window = activity.window
        val light = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK != Configuration.UI_MODE_NIGHT_YES
        if (Build.VERSION.SDK_INT < 35) {
            val background = TypedValue()
            if (activity.theme.resolveAttribute(android.R.attr.colorBackground, background, true)) {
                val color = if (background.resourceId != 0) activity.getColor(background.resourceId) else background.data
                window.statusBarColor = color
                window.navigationBarColor = color
            }
        }
        if (Build.VERSION.SDK_INT >= 30) {
            val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (light) mask else 0, mask)
        } else {
            val mask = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            window.decorView.systemUiVisibility = (window.decorView.systemUiVisibility and mask.inv()) or
                if (light) mask else 0
        }
        requestApplyInsets()
    }
    val initialLeft = paddingLeft
    val initialTop = paddingTop
    val initialRight = paddingRight
    val initialBottom = paddingBottom

    setOnApplyWindowInsetsListener { view, insets ->
        val left: Int
        val top: Int
        val right: Int
        val bottom: Int
        if (Build.VERSION.SDK_INT >= 30) {
            val safe = insets.getInsets(
                WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars() or
                    WindowInsets.Type.displayCutout() or WindowInsets.Type.ime()
            )
            left = safe.left
            top = safe.top
            right = safe.right
            bottom = safe.bottom
        } else if (Build.VERSION.SDK_INT >= 28) {
            val cutout = insets.displayCutout
            left = maxOf(insets.systemWindowInsetLeft, cutout?.safeInsetLeft ?: 0)
            top = maxOf(insets.systemWindowInsetTop, cutout?.safeInsetTop ?: 0)
            right = maxOf(insets.systemWindowInsetRight, cutout?.safeInsetRight ?: 0)
            bottom = maxOf(insets.systemWindowInsetBottom, cutout?.safeInsetBottom ?: 0)
        } else {
            left = insets.systemWindowInsetLeft
            top = insets.systemWindowInsetTop
            right = insets.systemWindowInsetRight
            bottom = insets.systemWindowInsetBottom
        }
        view.setPadding(initialLeft + left, initialTop + top, initialRight + right, initialBottom + bottom)
        insets
    }
    if (isAttachedToWindow) configureBars() else addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(view: View) {
            view.removeOnAttachStateChangeListener(this)
            configureBars()
        }
        override fun onViewDetachedFromWindow(view: View) = Unit
    })
}
