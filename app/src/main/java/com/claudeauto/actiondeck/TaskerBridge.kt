package com.claudeauto.actiondeck

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/**
 * The app never sends texts or plays audio itself. Each tap sends a broadcast that a
 * Tasker "Intent Received" profile picks up. Extras arrive in Tasker as local variables
 * (extra "text" -> %text, extra "state" -> %state).
 */
object TaskerBridge {
    const val TASKER_PACKAGE = "net.dinglisch.android.taskerm"

    const val ACTION_ARRIVED = "claudeauto.ARRIVED"
    const val ACTION_MESSAGE = "claudeauto.MESSAGE"
    const val ACTION_HEADING_HOME = "claudeauto.HEADING_HOME"
    const val ACTION_KIDS_AUDIO = "claudeauto.KIDS_AUDIO"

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
