package com.sergiocant9708.granjaedit

/** Un objeto del catálogo. [kind]: O objeto, W arma, S resortera, H sombrero, B botas, R anillo, C máquina. */
class CatalogItem(
    val section: String, val kind: String, val id: String, val name: String, val category: Int,
    val price: Int, val edibility: Int, val type: String, val extra: List<String>
) {
    val key get() = "$kind:$id"
    val stackable get() = kind == "O" || kind == "C"
}

/** Lista de objetos (assets/catalogo.tsv), generada del paquete stardew-valley-data (MIT). */
object Catalog {
    var entries: List<CatalogItem> = emptyList()
        private set
    private var byKey: Map<String, CatalogItem> = emptyMap()

    fun load(text: String) {
        entries = text.lineSequence().filter { it.isNotBlank() }.map { line ->
            val p = line.split('\t')
            CatalogItem(p[0], p[1], p[2], p[3], p[4].toInt(), p[5].toInt(), p[6].toInt(), p[7], p[8].split(';'))
        }.toList()
        byKey = entries.associateBy { it.key }
    }

    fun find(key: String) = byKey[key]
}

val QUALITIES = listOf("0" to "Normal", "1" to "Plata", "2" to "Oro", "4" to "Iridio")

data class Item(
    val slot: Int, val name: String, val stack: String, val quality: String,
    val empty: Boolean, val stackable: Boolean, val add: String? = null
)

private fun field(element: String, tag: String) =
    Regex("<$tag>([^<]*)</$tag>").find(element)?.groupValues?.get(1)

private fun unescape(text: String) = text.replace("&apos;", "'").replace("&quot;", "\"").replace("&amp;", "&")

/** Solo mira los datos propios del objeto, no los de cosas que lleve dentro. */
fun readItem(slot: Int, element: String): Item {
    val empty = element.startsWith("<Item") && element.endsWith("/>") && "nil=\"true\"" in element
    val opening = element.substringBefore('>')
    val stackable = "type=\"Object\"" in opening || "type=\"ColoredObject\"" in opening
    return Item(
        slot, unescape(field(element, "name").orEmpty()),
        field(element, "stack") ?: field(element, "Stack") ?: "1",
        field(element, "quality") ?: "0", empty, stackable
    )
}

fun newItem(e: CatalogItem, stack: String, quality: String): String {
    val type = when (e.kind) {
        "W" -> "MeleeWeapon"; "S" -> "Slingshot"; "H" -> "Hat"; "B" -> "Boots"; "R" -> "Ring"; else -> "Object"
    }
    val body = StringBuilder()
    fun tag(name: String, value: Any) { body.append("<$name>$value</$name>") }
    tag("isLostItem", false)
    tag("category", e.category)
    tag("name", e.name)
    if (e.id.toIntOrNull() != null) tag("parentSheetIndex", e.id)
    tag("itemId", e.id)
    when (e.kind) {
        "O", "C" -> {
            tag("stack", stack)
            tag("quality", if (e.kind == "C") "0" else quality)
            tag("type", e.type)
            tag("price", e.price)
            tag("edibility", e.edibility)
            tag("bigCraftable", e.kind == "C")
        }
        "W" -> {
            val (kind, min, max, speed, defense) = e.extra
            tag("type", kind)
            tag("initialParentTileIndex", e.id)
            tag("currentParentTileIndex", e.id)
            tag("indexOfMenuItemView", e.id)
            tag("minDamage", min)
            tag("maxDamage", max)
            tag("speed", speed)
            tag("addedPrecision", 0)
            tag("addedDefense", defense)
            tag("areaOfEffect", 0)
            tag("knockback", e.extra[5])
            tag("critChance", e.extra[6])
            tag("critMultiplier", e.extra[7])
        }
        "B" -> {
            tag("indexInTileSheet", e.id)
            tag("price", e.price)
            tag("defenseBonus", e.extra[0])
            tag("immunityBonus", e.extra[1])
        }
        "R" -> tag("price", e.price)
    }
    return "<Item xsi:type=\"$type\">$body</Item>"
}

/** Cambia cantidad y calidad de un objeto que ya está en el inventario. */
fun editItem(element: String, stack: String, quality: String): String {
    var out = element
    fun put(tags: List<String>, value: String) {
        val tag = tags.firstOrNull { field(out, it) != null }
        out = if (tag != null) out.replaceFirst(Regex("<$tag>[^<]*</$tag>"), "<$tag>$value</$tag>")
        else out.removeSuffix("</Item>") + "<${tags[0]}>$value</${tags[0]}></Item>"
    }
    if (stack != readItem(0, element).stack) put(listOf("stack", "Stack"), stack)
    if (quality != readItem(0, element).quality) put(listOf("quality"), quality)
    return out
}
