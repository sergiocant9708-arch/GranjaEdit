package com.sergiocant9708.granjaedit

import java.io.ByteArrayOutputStream
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream

/**
 * Edita un guardado de Stardew Valley cambiando SOLO el texto de los elementos pedidos.
 * El resto del archivo queda byte por byte igual (no se vuelve a generar el XML).
 */
class SaveFile private constructor(private var xml: String, private val compressed: Boolean) {

    private class Span(val start: Int, val end: Int)

    /** Posición de cada casilla del inventario del jugador principal, incluidas las vacías. */
    private val slots = ArrayList<IntRange>()

    /** Dónde termina cada lista del jugador principal (recetas, correo…). */
    private val lists = HashMap<String, IntRange>()

    val root: String get() = index.first
    private var cache: Pair<String, Map<String, Span>>? = null
    private val index: Pair<String, Map<String, Span>>
        get() = cache ?: scan().also { cache = it }

    /** Recorre el XML y anota dónde está el texto de cada elemento sin hijos. */
    private fun scan(): Pair<String, Map<String, Span>> {
        val found = HashMap<String, Span>()
        val names = ArrayList<String>()
        val starts = ArrayList<Int>()
        val hasChild = ArrayList<Boolean>()
        // Las entradas de un diccionario comparten nombre; se distinguen por su clave.
        val keys = ArrayList<String?>()
        var rootName = ""
        slots.clear()
        lists.clear()
        fun playerList() = names.size == 2 && names[1] == "player"
        val begins = ArrayList<Int>()
        val repeated = HashMap<String, Int>()
        fun inventory() = names.size == 3 && names[1] == "player" && names[2] == "items"
        var i = 0
        while (true) {
            val open = xml.indexOf('<', i)
            if (open < 0) break
            val close = xml.indexOf('>', open)
            require(close > 0) { "El archivo está incompleto" }
            i = close + 1
            val first = xml[open + 1]
            if (first == '?' || first == '!') continue
            if (first == '/') {
                require(names.isNotEmpty()) { "XML dañado" }
                val last = names.size - 1
                require(xml.substring(open + 2, close).trim() == names[last]) { "XML dañado" }
                if (!hasChild[last]) {
                    val path = path(names, keys)
                    found.putIfAbsent(path, Span(starts[last], open))
                    if (names[last] == "int") {
                        val n = repeated.getOrDefault(path, 0)
                        repeated[path] = n + 1
                        found["$path#$n"] = Span(starts[last], open)
                    }
                    if (names[last] == "string" && last >= 2 && names[last - 1] == "key") {
                        keys[last - 2] = xml.substring(starts[last], open)
                    }
                }
                names.removeAt(last); starts.removeAt(last); hasChild.removeAt(last); keys.removeAt(last)
                val begin = begins.removeAt(last)
                if (inventory()) slots.add(begin..close)
                if (playerList()) lists[xml.substring(open + 2, close).trim()] = open until open
                continue
            }
            val selfClosed = xml[close - 1] == '/'
            var n = open + 1
            while (n < close && !xml[n].isWhitespace() && xml[n] != '/') n++
            val name = xml.substring(open + 1, n)
            if (names.isEmpty()) rootName = name else hasChild[hasChild.size - 1] = true
            if (selfClosed) {
                if (inventory()) slots.add(open..close)
                if (playerList()) lists[name] = open..close
            } else {
                names.add(name); starts.add(close + 1); hasChild.add(false); keys.add(null); begins.add(open)
            }
        }
        require(rootName.isNotEmpty() && names.isEmpty()) { "El archivo está incompleto" }
        return rootName to found
    }

    private fun path(names: List<String>, keys: List<String?>): String {
        val out = StringBuilder()
        for (k in 1 until names.size) {
            if (out.isNotEmpty()) out.append('/')
            out.append(names[k])
            keys[k]?.let { out.append('[').append(it).append(']') }
        }
        return out.toString()
    }

    fun get(path: String): String? = index.second[path]?.let { xml.substring(it.start, it.end) }

    /** Cambia el texto de un elemento que ya existe. Devuelve false si el archivo no lo tiene. */
    fun set(path: String, value: String): Boolean {
        val span = index.second[path] ?: return false
        require(value.none { it == '<' || it == '>' || it == '&' }) { "Valor no válido" }
        if (xml.substring(span.start, span.end) == value) return true
        xml = xml.substring(0, span.start) + value + xml.substring(span.end)
        cache = null
        return true
    }

    /** Todas las rutas de elementos sin hijos. */
    fun paths(): Set<String> = index.second.keys

    /** El XML completo de cada casilla del inventario. */
    fun items(): List<String> {
        index
        return slots.map { xml.substring(it.first, it.last + 1) }
    }

    fun setItem(slot: Int, element: String) {
        index
        val range = slots[slot]
        xml = xml.substring(0, range.first) + element + xml.substring(range.last + 1)
        cache = null
    }

    /** Agrega elementos al final de una lista del jugador. */
    fun append(list: String, content: String): Boolean {
        index
        val at = lists[list] ?: return false
        xml = if (at.isEmpty()) xml.substring(0, at.first) + content + xml.substring(at.first)
        else xml.substring(0, at.first) + "<$list>$content</$list>" + xml.substring(at.last + 1)
        cache = null
        return true
    }

    /** Textos de una lista de <string> del jugador, como el correo recibido. */
    fun strings(list: String): Set<String> {
        val block = Regex("<$list>(.*?)</$list>", RegexOption.DOT_MATCHES_ALL)
        val player = xml.substringAfter("<player>").substringBefore("</player>")
        val inside = block.find(player)?.groupValues?.get(1) ?: return emptySet()
        return Regex("<string>([^<]*)</string>").findAll(inside).map { it.groupValues[1] }.toSet()
    }

    fun bytes(): ByteArray {
        val plain = xml.toByteArray(Charsets.UTF_8)
        if (!compressed) return plain
        val out = ByteArrayOutputStream()
        DeflaterOutputStream(out).use { it.write(plain) }
        return out.toByteArray()
    }

    companion object {
        /** El BOM inicial, si lo hay, se conserva como primer carácter del texto. */
        fun parse(data: ByteArray): SaveFile {
            val compressed = data.size > 2 && data[0] == 0x78.toByte()
            val plain = if (compressed) InflaterInputStream(data.inputStream()).use { it.readBytes() } else data
            val file = SaveFile(plain.toString(Charsets.UTF_8), compressed)
            require(file.root == "SaveGame" || file.root == "Farmer") { "No es un guardado de Stardew Valley" }
            return file
        }
    }
}
