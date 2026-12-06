package com.claudeauto.actiondeck

import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template

/** Step 2 of the Message Bronwyn flow: tap a preset, it sends, and we return to Family. */
class PresetScreen(carContext: CarContext, private val state: DeckState) : Screen(carContext) {

    @Suppress("DEPRECATION")
    override fun onGetTemplate(): Template {
        val list = ItemList.Builder()
        PRESETS.forEach { text ->
            list.addItem(
                Row.Builder()
                    .setTitle(text)
                    .setImage(carContext.icon(R.drawable.ic_send))
                    .setOnClickListener { onPreset(text) }
                    .build()
            )
        }
        return ListTemplate.Builder()
            .setTitle("Message Bronwyn")
            .setHeaderAction(Action.BACK)
            .setSingleList(list.build())
            .build()
    }

    private fun onPreset(text: String) {
        if (TaskerBridge.send(carContext, TaskerBridge.ACTION_MESSAGE, mapOf("text" to text))) {
            state.messageSentAt = System.currentTimeMillis()
        } else {
            CarToast.makeText(carContext, TaskerBridge.NOT_INSTALLED_MESSAGE, CarToast.LENGTH_LONG).show()
        }
        screenManager.pop()
    }

    companion object {
        /** Muse's presets, approved by Brian on Dec 5. */
        val PRESETS = listOf(
            "On my way",
            "Running a few minutes late",
            "Got them — heading home",
        )
    }
}
