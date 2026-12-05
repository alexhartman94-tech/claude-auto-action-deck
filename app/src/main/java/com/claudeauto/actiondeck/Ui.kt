package com.claudeauto.actiondeck

import androidx.annotation.DrawableRes
import androidx.car.app.CarContext
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Muse's signals. Neutral uses the host's default color so it reads in day and night themes. */
enum class Signal { NEUTRAL, SPEAKING, CONFIRMED, ALERT }

fun CarContext.icon(@DrawableRes res: Int, signal: Signal = Signal.NEUTRAL): CarIcon {
    val tint = when (signal) {
        Signal.NEUTRAL -> CarColor.DEFAULT
        Signal.SPEAKING -> custom(R.color.speaking_dark, R.color.speaking_light)
        Signal.CONFIRMED -> custom(R.color.confirmed_dark, R.color.confirmed_light)
        Signal.ALERT -> custom(R.color.alert_dark, R.color.alert_light)
    }
    return CarIcon.Builder(IconCompat.createWithResource(this, res)).setTint(tint).build()
}

/** CarColor.createCustom takes (day color, night color). Night = dark theme = brighter hex. */
private fun CarContext.custom(darkRes: Int, lightRes: Int): CarColor =
    CarColor.createCustom(
        ContextCompat.getColor(this, lightRes),
        ContextCompat.getColor(this, darkRes),
    )

fun clock(epochMillis: Long): String =
    SimpleDateFormat("h:mm a", Locale.US).format(Date(epochMillis))
