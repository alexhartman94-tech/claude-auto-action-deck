package com.claudeauto.actiondeck

import android.content.Intent
import android.content.pm.ApplicationInfo
import androidx.car.app.CarAppService
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

/** Entry point Android Auto binds to. Declared in the IoT category in the manifest. */
class ActionDeckService : CarAppService() {

    override fun createHostValidator(): HostValidator {
        val debuggable = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        return if (debuggable) {
            // Debug builds also accept the Desktop Head Unit and test hosts.
            HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        } else {
            // Release builds only talk to Google's Android Auto hosts.
            HostValidator.Builder(applicationContext)
                .addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample)
                .build()
        }
    }

    override fun onCreateSession(): Session = FamilySession()
}

/** One session per Android Auto connection. Ending the session = the car disconnected. */
class FamilySession : Session() {

    override fun onCreateScreen(intent: Intent): Screen {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                // Spec: Mark Arrived and the sent states reset on the next car disconnect.
                DeckState(carContext).resetOnDisconnect()
            }
        })
        return FamilyScreen(carContext)
    }
}
