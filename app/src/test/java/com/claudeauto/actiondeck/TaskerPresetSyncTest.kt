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

    @Test fun taskerAllowListMatchesAppPresets() {
        val xml = File("../tasker/ClaudeAuto.prj.xml").readText(Charsets.UTF_8)
        val task = xml.substringAfter("<nme>CA Message</nme>").substringBefore("</Task>")
        val rule = Regex("<lhs>%text</lhs><op>2</op><rhs>(.*?)</rhs>").find(task)
            ?: error("CA Message has no %text allow-list condition")
        assertEquals(PresetScreen.PRESETS.toSet(), rule.groupValues[1].split("/").toSet())
    }
}
