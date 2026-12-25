package local.etikett

/** Byte commands of the Fichero 5836 / AiYin D11s (96-dot head, 203 dpi). */
object Protocol {
    const val HEAD_DOTS = 96
    const val DOTS_PER_MM = 8

    /**
     * The head starts about 2 mm behind the leading edge of the label (measured on prints).
     * That strip cannot be printed, so its rows are left out to keep the rest in place.
     */
    const val LEAD_DOTS = 16

    val STATUS = bytes(0x10, 0xFF, 0x40)
    val DENSITY_MEDIUM = bytes(0x10, 0xFF, 0x10, 0x00, 0x01)
    val PAPER_GAP = bytes(0x10, 0xFF, 0x84, 0x00)
    val WAKE = ByteArray(12)
    val ENABLE = bytes(0x10, 0xFF, 0xFE, 0x01)
    val NEXT_LABEL = bytes(0x1D, 0x0C)
    val STOP = bytes(0x10, 0xFF, 0xFE, 0x45)

    /**
     * Packs a landscape label ([length] x 96 dots) into a raster command,
     * rotated 90° counter-clockwise because the text runs along the tape.
     * The right end of the label leaves the printer first, so [LEAD_DOTS] are cut there.
     */
    fun raster(length: Int, isBlack: (x: Int, y: Int) -> Boolean): ByteArray {
        val rowBytes = HEAD_DOTS / 8
        val rows = length - LEAD_DOTS
        val header = bytes(0x1D, 0x76, 0x30, 0, rowBytes, 0, rows and 0xFF, rows shr 8)
        val out = header.copyOf(header.size + rowBytes * rows)
        for (row in 0 until rows) for (dot in 0 until HEAD_DOTS) {
            if (isBlack(rows - 1 - row, dot)) {
                val i = header.size + row * rowBytes + dot / 8
                out[i] = (out[i].toInt() or (0x80 shr (dot % 8))).toByte()
            }
        }
        return out
    }

    /** Problem reported by the status byte, or null if the printer can print. */
    fun problem(status: Int): String? = when {
        status and 0x02 != 0 -> "Die Druckerklappe ist offen."
        status and 0x04 != 0 -> "Keine Etiketten im Drucker."
        status and 0x50 != 0 -> "Der Drucker ist zu heiß. Kurz abkühlen lassen."
        else -> null
    }

    /** Problem in an `FF nn` error reply, which uses other bits than the status byte. */
    fun errorReply(reply: ByteArray): String? {
        if (reply.size < 2 || reply[0] != 0xFF.toByte()) return null
        val bits = reply[1].toInt()
        return when {
            bits and 0x01 != 0 -> "Der Drucker ist zu heiß. Kurz abkühlen lassen."
            bits and 0x02 != 0 -> "Die Druckerklappe ist offen."
            bits and 0x04 != 0 -> "Keine Etiketten im Drucker."
            bits and 0x08 != 0 -> "Der Akku des Druckers ist leer."
            else -> "Der Drucker meldet einen Fehler."
        }
    }

    fun isDone(reply: ByteArray) =
        reply.isNotEmpty() && (reply[0] == 0xAA.toByte() || reply.decodeToString().startsWith("OK"))

    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }
}
