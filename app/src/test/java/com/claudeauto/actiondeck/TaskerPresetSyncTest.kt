package com.claudeauto.actiondeck

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * Tasker's CA Message task only texts wording on its allow-list (any app can send the
 * broadcast). If the presets change in the app but not in the Tasker file, a preset would be
 * silently refused in the car. This test fails the build instead.
 */
class TaskerPresetSyncTest {

    private val xml = File("../tasker/ClaudeAuto.prj.xml").readText(Charsets.UTF_8)

    private fun allowList(task: String): Set<String> {
        val body = xml.substringAfter("<nme>$task</nme>").substringBefore("</Task>")
        val rule = Regex("<lhs>%text</lhs><op>2</op><rhs>(.*?)</rhs>").find(body)
            ?: error("$task has no %text allow-list condition")
        return rule.groupValues[1].split("/").toSet()
    }

    @Test fun messagePresetsMatch() {
        assertEquals(PresetScreen.PRESETS.toSet(), allowList("CA Message"))
    }

    @Test fun onMyWayWordingMatches() {
        assertEquals(JobContact.ALLOWED_MESSAGES.toSet(), allowList("CA On My Way"))
    }
}
