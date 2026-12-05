package com.g2ray.client.vpn

import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class EventStreamBodyReaderTest {
    @Test
    fun countsEncodedBytesAndBothDelimiters() {
        val body = Buffer().writeUtf8("\u00e9\r\nX\n\r\n")
        val reader = EventStreamBodyReader(body, 8L)
        assertEquals("\u00e9", reader.readLine())
        assertEquals(4L, reader.bytesConsumed)
        assertEquals("X", reader.readLine())
        assertEquals(6L, reader.bytesConsumed)
        assertEquals("", reader.readLine())
        assertEquals(8L, reader.bytesConsumed)
        assertThrows(IllegalArgumentException::class.java) { reader.readLine() }
    }

    @Test
    fun rejectsDelimiterBeyondBudgetWithoutConsumingPartialLine() {
        val body = Buffer().writeUtf8("ok\nx\r\n")
        val reader = EventStreamBodyReader(body, 5L)
        assertEquals("ok", reader.readLine())
        assertThrows(IllegalArgumentException::class.java) { reader.readLine() }
        assertEquals(3L, reader.bytesConsumed)
        assertEquals("x\r\n", body.readUtf8())
    }

    @Test
    fun enforcesLineLengthWithEitherDelimiter() {
        val limit = "z".repeat(32_768)
        for (delimiter in listOf("\n", "\r\n")) {
            val exact = Buffer().writeUtf8(limit + delimiter)
            assertEquals(limit, EventStreamBodyReader(exact, exact.size).readLine())
            val oversized = Buffer().writeUtf8(limit + "z" + delimiter)
            val reader = EventStreamBodyReader(oversized, oversized.size)
            assertThrows(IllegalArgumentException::class.java) { reader.readLine() }
            assertEquals(0L, reader.bytesConsumed)
        }
    }
}
