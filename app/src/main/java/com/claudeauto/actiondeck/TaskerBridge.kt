package com.claudeauto.actiondeck

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/**
 * The app never sends texts or plays audio itself. Each tap sends a broadcast that a
 * Tasker "Intent Received" profile picks up. Extras arrive in Tasker as local variables
 * (extra "text" -> %text).
 *
 * Any app on the phone can send these same broadcasts, so the Tasker side only texts
 * fixed wording: CA Message refuses any %text that isn't one of PresetScreen.PRESETS.
 * Keep the two lists in sync when presets change.
 */
object TaskerBridge {
    const val TASKER_PACKAGE = "net.dinglisch.android.taskerm"

    const val ACTION_ARRIVED = "claudeauto.ARRIVED"
    const val ACTION_MESSAGE = "claudeauto.MESSAGE"
    const val ACTION_HEADING_HOME = "claudeauto.HEADING_HOME"
    const val ACTION_ON_MY_WAY = "claudeauto.ON_MY_WAY"
    const val ACTION_NOTE_SAVED = "claudeauto.NOTE_SAVED"

    /** What happened + how to fix, short enough for a car toast. */
    const val NOT_INSTALLED_MESSAGE = "Not sent: Tasker isn't on your phone"

    fun isTaskerInstalled(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(TASKER_PACKAGE, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    /** Returns false if Tasker isn't installed, so the screen can say so. */
    fun send(context: Context, action: String, extras: Map<String, String> = emptyMap()): Boolean {
        if (!isTaskerInstalled(context)) return false
        val intent = Intent(action).setPackage(TASKER_PACKAGE)
        extras.forEach { (k, v) -> intent.putExtra(k, v) }
        context.sendBroadcast(intent)
        return true
    }
}
