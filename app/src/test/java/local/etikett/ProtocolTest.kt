package local.etikett

import org.junit.Assert.*
import org.junit.Test

class ProtocolTest {
    private fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test fun headerAndSize() {
        val r = Protocol.raster(400) { _, _ -> false }
        assertArrayEquals(b(0x1D, 0x76, 0x30, 0, 12, 0, 0x80, 0x01), r.copyOf(8))
        assertEquals(8 + 384 * 12, r.size)
    }

    @Test fun rotatesCounterClockwise() {
        // top right of the printable part = first dot of the first row
        val topRight = Protocol.raster(240) { x, y -> x == 223 && y == 0 }
        assertEquals(0x80.toByte(), topRight[8])
        // bottom left = last dot of the last row
        val bottomLeft = Protocol.raster(240) { x, y -> x == 0 && y == 95 }
        assertEquals(0x01.toByte(), bottomLeft.last())
        assertEquals(1, bottomLeft.drop(8).count { it.toInt() != 0 })
    }

    @Test fun replies() {
        assertNull(Protocol.problem(0x00))
        assertNull(Protocol.problem(0x20)) // charging
        assertNotNull(Protocol.problem(0x04))
        assertTrue(Protocol.isDone(b(0xAA)))
        assertTrue(Protocol.isDone("OK".toByteArray()))
        assertFalse(Protocol.isDone(b(0xFF, 0x04)))
        assertEquals("Keine Etiketten im Drucker.", Protocol.errorReply(b(0xFF, 0x04)))
    }
}
