package com.sergiocant9708.granjaedit

/** Marcas de correo que el juego revisa para saber qué está desbloqueado. */
val KEYS = listOf(
    "HasRustyKey" to "Llave oxidada", "HasSkullKey" to "Llave calavera", "HasSpecialCharm" to "Amuleto especial",
    "HasClubCard" to "Tarjeta del club", "HasDwarvishTranslationGuide" to "Guía de traducción enana",
    "HasMagnifyingGlass" to "Lupa", "HasTownKey" to "Llave del pueblo"
)

val REPAIRS = listOf(
    "ccPantry" to "Invernadero", "ccCraftsRoom" to "Puente de la cantera", "ccFishTank" to "Quitar la roca brillante",
    "ccBoilerRoom" to "Vagonetas", "ccVault" to "Autobús"
)

val RECIPES = listOf(
    "Chest" to "Cofre", "Torch" to "Antorcha", "Scarecrow" to "Espantapájaros", "Sprinkler" to "Aspersor",
    "Quality Sprinkler" to "Aspersor de calidad", "Iridium Sprinkler" to "Aspersor de iridio",
    "Furnace" to "Horno", "Charcoal Kiln" to "Horno de carbón", "Bee House" to "Colmena", "Keg" to "Barril",
    "Preserves Jar" to "Tarro de conservas", "Cask" to "Tonel", "Mayonnaise Machine" to "Máquina de mayonesa",
    "Cheese Press" to "Prensa de queso", "Loom" to "Telar", "Oil Maker" to "Prensa de aceite",
    "Seed Maker" to "Productor de semillas", "Crystalarium" to "Cristalario", "Recycling Machine" to "Recicladora",
    "Lightning Rod" to "Pararrayos", "Tapper" to "Extractor de savia", "Worm Bin" to "Caja de gusanos",
    "Staircase" to "Escalera", "Cherry Bomb" to "Bomba cereza", "Bomb" to "Bomba", "Mega Bomb" to "Megabomba",
    "Basic Fertilizer" to "Abono básico", "Quality Fertilizer" to "Abono de calidad"
)

val LOOKS = listOf(
    Triple("hair", "Peinado", 0..73), Triple("skin", "Tono de piel", 0..23), Triple("accessory", "Accesorio (-1 = ninguno)", -1..29)
)

val COLORS = listOf("hairstyleColor" to "Color de pelo", "newEyeColor" to "Color de ojos", "pantsColor" to "Color del pantalón")

val PALETTE = listOf(
    "#1A1A1A" to "Negro", "#6B4226" to "Castaño", "#E8C25A" to "Rubio", "#C0392B" to "Rojo", "#E67E22" to "Naranja",
    "#2E8B57" to "Verde", "#2F6FD0" to "Azul", "#8E44AD" to "Morado", "#E86FA5" to "Rosa", "#EEEEEE" to "Blanco"
)

fun readColor(s: SaveFile, name: String): String {
    val rgb = listOf("R", "G", "B").map { s.get("player/$name/$it")?.toIntOrNull() ?: return "" }
    return "#%02X%02X%02X".format(rgb[0], rgb[1], rgb[2])
}

fun writeColor(s: SaveFile, name: String, hex: String) {
    val (r, g, b) = listOf(1, 3, 5).map { hex.substring(it, it + 2).toInt(16) }
    for ((part, value) in listOf("R" to r, "G" to g, "B" to b)) {
        require(s.set("player/$name/$part", value.toString())) { "Este guardado no tiene ese color" }
    }
    val alpha = s.get("player/$name/A")?.toLongOrNull() ?: 255L
    s.set("player/$name/PackedValue", (r.toLong() or (g.toLong() shl 8) or (b.toLong() shl 16) or (alpha shl 24)).toString())
}

/** Qué marcas y recetas ya tiene la partida. */
fun readUnlocked(s: SaveFile): Set<String> {
    val mail = s.strings("mailReceived")
    val recipes = s.strings("craftingRecipes")
    return (KEYS + REPAIRS).map { it.first }.filter { it in mail }.toSet() +
        RECIPES.map { it.first }.filter { it in recipes }
}

fun unlock(s: SaveFile, id: String) {
    if (id in readUnlocked(s)) return
    val ok = if (RECIPES.any { it.first == id }) {
        s.append("craftingRecipes", "<item><key><string>$id</string></key><value><int>0</int></value></item>")
    } else {
        require((KEYS + REPAIRS).any { it.first == id }) { "Desbloqueo desconocido" }
        s.append("mailReceived", "<string>$id</string>")
    }
    require(ok) { "Este guardado no tiene la lista necesaria" }
}
