package com.claudeauto.actiondeck

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class WavTest {
    @Test fun headerDescribes16kMono16Bit() {
        val out = ByteArrayOutputStream()
        NoteRecorder.writeWav(out, ByteArray(32000), rate = 16000)
        val b = ByteBuffer.wrap(out.toByteArray()).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(44 + 32000, out.size())
        assertEquals("RIFF", String(out.toByteArray(), 0, 4))
        assertEquals(1, b.getShort(22).toInt())   // mono
        assertEquals(16000, b.getInt(24))         // sample rate
        assertEquals(16, b.getShort(34).toInt())  // bits per sample
        assertEquals(32000, b.getInt(40))         // data size
    }
}
