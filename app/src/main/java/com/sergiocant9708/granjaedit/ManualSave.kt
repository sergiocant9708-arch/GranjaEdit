package com.sergiocant9708.granjaedit

/**
 * BACKUP_SAVE acompaña al guardado manual (el archivo que termina en _SVBAK). Es binario:
 * … posición del jugador, hora (entero de 4 bytes, little-endian) y la estación como texto al final.
 */
object ManualSave {
    const val FILE = "BACKUP_SAVE"
    const val SUFFIX = "_SVBAK"

    private fun timeAt(data: ByteArray): Int? {
        for (season in listOf("spring", "summer", "fall", "winter")) {
            val at = data.size - season.length - 1
            if (at >= 4 && data[at].toInt() == season.length &&
                String(data, at + 1, season.length, Charsets.US_ASCII) == season
            ) return at - 4
        }
        return null
    }

    fun valid(time: Int) = time in 600..2600 && time % 100 < 60

    /** 750 significa 7:50. Devuelve null si el formato no es el esperado. */
    fun readTime(data: ByteArray): Int? {
        val at = timeAt(data) ?: return null
        var n = 0
        for (i in 3 downTo 0) n = (n shl 8) or (data[at + i].toInt() and 0xFF)
        return n.takeIf { valid(it) }
    }

    fun writeTime(data: ByteArray, time: Int): ByteArray {
        require(valid(time) && readTime(data) != null) { "No reconozco la hora de este guardado" }
        val at = timeAt(data)!!
        return data.copyOf().also { for (i in 0..3) it[at + i] = (time ushr (8 * i)).toByte() }
    }

    fun addMinutes(time: Int, minutes: Int): Int {
        val total = (time / 100 * 60 + time % 100 + minutes).coerceIn(6 * 60, 26 * 60)
        return total / 60 * 100 + total % 60
    }

    fun label(time: Int): String {
        val h = time / 100 % 24
        return "%d:%02d %s".format(if (h % 12 == 0) 12 else h % 12, time % 100, if (h < 12) "a. m." else "p. m.")
    }
}
