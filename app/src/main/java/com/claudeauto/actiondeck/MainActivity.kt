package com.claudeauto.actiondeck

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.TextView

/**
 * Minimal phone screen. Claude Auto runs inside Android Auto; this screen only gives the app a
 * phone icon so it can be found and opened once (which also takes it out of Android's
 * "stopped" state after install).
 */
class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (24 * resources.displayMetrics.density).toInt()
        setContentView(TextView(this).apply {
            text = "Claude Auto is installed.\n\nIt runs inside Android Auto in the car.\n" +
                "If it isn't in Android Auto's launcher yet, plug into the car and check the app grid, " +
                "or see Settings > Connected devices > Android Auto > Customize launcher.\n\n" +
                "Version ${packageManager.getPackageInfo(packageName, 0).versionName}"
            textSize = 18f
            gravity = Gravity.CENTER
            setPadding(pad, pad, pad, pad)
        })
    }
}
