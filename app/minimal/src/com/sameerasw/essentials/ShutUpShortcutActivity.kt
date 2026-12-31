package com.sameerasw.essentials

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.TextView

class ShutUpShortcutActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply {
            text = "Preparing protection…"
            textSize = 18f
            gravity = Gravity.CENTER
            applySystemBarInsets()
        })
        if (savedInstanceState == null) {
            val target = intent.getStringExtra("package_name")
            if (target.isNullOrBlank()) finish() else SessionService.begin(this, target)
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) finish()
    }
}
