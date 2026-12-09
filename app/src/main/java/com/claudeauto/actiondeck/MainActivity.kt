package com.claudeauto.actiondeck

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Phone screen. DashDeck runs inside Android Auto; this screen gives it a phone icon and is
 * where the one-time permissions are granted (doing it here, parked, beats prompts in the car).
 */
class MainActivity : Activity() {

    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (24 * resources.displayMetrics.density).toInt()
        status = TextView(this).apply { textSize = 18f; gravity = Gravity.CENTER }
        val button = Button(this).apply {
            text = "Allow calendar, contacts and mic"
            setOnClickListener { requestPermissions(PERMISSIONS, 1) }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(pad, pad, pad, pad)
            addView(status)
            addView(button)
        })
        render()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        render()
    }

    private fun render() {
        val missing = PERMISSIONS.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
            .map { LABELS[it] }.filterNotNull()
        status.text = "DashDeck is installed.\n\nIt runs inside Android Auto in the car.\n\n" +
            (if (missing.isEmpty()) "All set: calendar, contacts and mic are allowed.\n\n"
            else "Still needed: ${missing.joinToString(", ")}. Tap the button below.\n\n") +
            "Version ${packageManager.getPackageInfo(packageName, 0).versionName}"
    }

    private companion object {
        val PERMISSIONS = arrayOf(
            Manifest.permission.READ_CALENDAR,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.RECORD_AUDIO,
            "com.google.android.gms.permission.CAR_SPEED",
            "com.google.android.gms.permission.CAR_MILEAGE",
            // Android 13+: lets the player show its controls on the phone too.
            Manifest.permission.POST_NOTIFICATIONS,
        )
        // Car speed/odometer may be granted by Android Auto itself, so they aren't listed as missing.
        val LABELS = mapOf(
            Manifest.permission.READ_CALENDAR to "calendar",
            Manifest.permission.READ_CONTACTS to "contacts",
            Manifest.permission.RECORD_AUDIO to "microphone",
        )
    }
}
