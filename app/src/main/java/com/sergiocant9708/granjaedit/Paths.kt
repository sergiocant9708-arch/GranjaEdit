package com.sergiocant9708.granjaedit

/** Carpetas de partidas. El servicio de iAdb solo trabaja dentro del almacenamiento del celular. */
object Paths {
    const val STORAGE = "/storage/emulated/0"

    val ROOTS = listOf(
        "/storage/emulated/0/Android/data/com.chucklefish.stardewvalley/files/Saves",
        "/storage/emulated/0/StardewValley/Saves"
    )

    fun normalize(path: String): String? {
        val parts = path.split('/').filter { it.isNotEmpty() }
        if (parts.any { it == "." || it == ".." }) return null
        val clean = "/" + parts.joinToString("/")
        return clean.takeIf { c -> c == STORAGE || c.startsWith("$STORAGE/") }
    }
}

data class Entry(val name: String, val isDir: Boolean, val size: Long) {
    companion object {
        fun encode(e: Entry) = "${if (e.isDir) "d" else "f"}\t${e.size}\t${e.name}"
        fun decode(line: String): Entry? {
            val p = line.split('\t', limit = 3)
            if (p.size != 3) return null
            return Entry(p[2], p[0] == "d", p[1].toLongOrNull() ?: 0L)
        }
    }
}
