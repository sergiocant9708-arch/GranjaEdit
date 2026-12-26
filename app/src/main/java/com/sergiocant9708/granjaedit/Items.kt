package com.sergiocant9708.granjaedit

/** Recursos que se pueden poner en una casilla vacía. */
class Resource(val id: Int, val name: String, val label: String, val category: Int, val price: Int)

val RESOURCES = listOf(
    Resource(388, "Wood", "Madera", -16, 2),
    Resource(709, "Hardwood", "Madera noble", -16, 15),
    Resource(390, "Stone", "Piedra", -16, 2),
    Resource(771, "Fiber", "Fibra", -16, 1),
    Resource(330, "Clay", "Arcilla", -16, 20),
    Resource(382, "Coal", "Carbón", -15, 15),
    Resource(378, "Copper Ore", "Mineral de cobre", -15, 5),
    Resource(380, "Iron Ore", "Mineral de hierro", -15, 10),
    Resource(384, "Gold Ore", "Mineral de oro", -15, 25),
    Resource(386, "Iridium Ore", "Mineral de iridio", -15, 100),
    Resource(334, "Copper Bar", "Lingote de cobre", -15, 60),
    Resource(335, "Iron Bar", "Lingote de hierro", -15, 120),
    Resource(336, "Gold Bar", "Lingote de oro", -15, 250),
    Resource(337, "Iridium Bar", "Lingote de iridio", -15, 1000),
    Resource(72, "Diamond", "Diamante", -2, 750),
    Resource(74, "Prismatic Shard", "Esquirla prismática", -2, 2000)
)

val QUALITIES = listOf("0" to "Normal", "1" to "Plata", "2" to "Oro", "4" to "Iridio")

data class Item(
    val slot: Int, val name: String, val stack: String, val quality: String,
    val empty: Boolean, val stackable: Boolean, val add: Int? = null
)

private fun field(element: String, tag: String) =
    Regex("<$tag>([^<]*)</$tag>").find(element)?.groupValues?.get(1)

/** Solo mira los datos propios del objeto, no los de cosas que lleve dentro. */
fun readItem(slot: Int, element: String): Item {
    val empty = element.startsWith("<Item") && element.endsWith("/>") && "nil=\"true\"" in element
    val opening = element.substringBefore('>')
    val stackable = "type=\"Object\"" in opening || "type=\"ColoredObject\"" in opening
    return Item(
        slot, field(element, "name").orEmpty(),
        field(element, "stack") ?: field(element, "Stack") ?: "1",
        field(element, "quality") ?: "0", empty, stackable
    )
}

fun newItem(r: Resource, stack: String, quality: String) =
    "<Item xsi:type=\"Object\"><isLostItem>false</isLostItem><category>${r.category}</category>" +
        "<name>${r.name}</name><parentSheetIndex>${r.id}</parentSheetIndex><itemId>${r.id}</itemId>" +
        "<stack>$stack</stack><quality>$quality</quality><type>Basic</type><price>${r.price}</price>" +
        "<bigCraftable>false</bigCraftable></Item>"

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
