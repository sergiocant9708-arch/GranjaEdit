package com.sergiocant9708.granjaedit

val SEASONS = listOf("spring" to "Primavera", "summer" to "Verano", "fall" to "Otoño", "winter" to "Invierno")

private val WEATHER_NAMES = listOf("Sun" to "Soleado", "Rain" to "Lluvia", "Wind" to "Viento", "Storm" to "Tormenta", "Snow" to "Nieve")
private val WEATHER_NUMBERS = listOf("0" to "Soleado", "1" to "Lluvia", "2" to "Viento", "3" to "Tormenta", "5" to "Nieve")
private const val WEATHER_DEFAULT = "locationWeather/item[Default]/value/LocationWeather/weatherForTomorrow"

data class Values(
    val money: String, val health: String, val maxHealth: String, val stamina: String, val maxStamina: String,
    val year: String, val season: String, val day: String, val luck: String, val weather: String,
    val levels: List<String> = emptyList(),
    val hearts: Map<String, String> = emptyMap(),
    val items: List<Item> = emptyList(),
    val looks: Map<String, String> = emptyMap(),
    val colors: Map<String, String> = emptyMap(),
    val unlocked: Set<String> = emptySet(),
    val extras: Map<String, String> = emptyMap()
)

val EXTRAS = listOf(
    Triple("clubCoins", "Monedas del casino", 0..9_999_999),
    Triple("qiGems", "Gemas Qi", 0..99_999),
    Triple("trashCanLevel", "Nivel del basurero", 0..4),
    Triple("maxItems", "Espacios de la mochila", 12..36)
)

/** En el orden en que el juego guarda la experiencia. */
val SKILLS = listOf(
    "farmingLevel" to "Agricultura", "fishingLevel" to "Pesca", "foragingLevel" to "Recolección",
    "miningLevel" to "Minería", "combatLevel" to "Combate"
)
private val EXPERIENCE = listOf(0, 100, 380, 770, 1300, 2150, 3300, 4800, 6900, 10000, 15000)

private const val POINTS = "/value/Friendship/Points"
private const val FRIENDS = "player/friendshipData/item["

private fun readHearts(s: SaveFile): Map<String, String> = s.paths()
    .filter { it.startsWith(FRIENDS) && it.endsWith("]$POINTS") }
    .map { it.removePrefix(FRIENDS).removeSuffix("]$POINTS") }
    .sorted()
    .associateWith { ((s.get("$FRIENDS$it]$POINTS")?.toIntOrNull() ?: 0) / 250).toString() }

fun readValues(s: SaveFile) = Values(
    money = s.get("player/money").orEmpty(),
    health = s.get("player/health").orEmpty(),
    maxHealth = s.get("player/maxHealth").orEmpty(),
    stamina = s.get("player/stamina").orEmpty(),
    maxStamina = s.get("player/maxStamina").orEmpty(),
    year = s.get("year").orEmpty(),
    season = s.get("currentSeason").orEmpty(),
    day = s.get("dayOfMonth").orEmpty(),
    luck = s.get("dailyLuck").orEmpty(),
    weather = s.get("weatherForTomorrow") ?: s.get(WEATHER_DEFAULT).orEmpty(),
    levels = SKILLS.map { s.get("player/${it.first}").orEmpty() },
    hearts = readHearts(s),
    items = s.items().mapIndexed { i, e -> readItem(i, e) },
    looks = LOOKS.mapNotNull { look -> s.get("player/${look.first}")?.let { look.first to it } }.toMap(),
    colors = COLORS.associate { it.first to readColor(s, it.first) }.filterValues { it.isNotEmpty() },
    unlocked = readUnlocked(s),
    extras = EXTRAS.mapNotNull { x -> s.get("player/${x.first}")?.let { x.first to it } }.toMap()
)

fun weatherOptions(current: String) = if (current.toIntOrNull() != null) WEATHER_NUMBERS else WEATHER_NAMES

private fun whole(text: String, range: IntRange, label: String): String {
    val n = text.trim().toIntOrNull()
    require(n != null && n in range) { "$label: escribe un número entre ${range.first} y ${range.last}" }
    return n.toString()
}

/** Comprueba los valores modificados. Lanza un error con el motivo si alguno no sirve. */
fun changes(old: Values, new: Values): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    fun number(a: String, b: String, range: IntRange, label: String, key: String) {
        if (a != b) out[key] = whole(b, range, label)
    }
    number(old.money, new.money, 0..99_999_999, "Dinero", "money")
    number(old.health, new.health, 1..9999, "Salud", "health")
    number(old.maxHealth, new.maxHealth, 1..9999, "Salud máxima", "maxHealth")
    number(old.stamina, new.stamina, 1..9999, "Energía", "stamina")
    number(old.maxStamina, new.maxStamina, 1..9999, "Energía máxima", "maxStamina")
    number(old.year, new.year, 1..999, "Año", "year")
    number(old.day, new.day, 1..28, "Día", "day")
    if (old.season != new.season) {
        require(SEASONS.any { it.first == new.season }) { "Estación no válida" }
        out["season"] = new.season
    }
    if (old.luck != new.luck) {
        val n = new.luck.trim().replace(',', '.').toDoubleOrNull()
        require(n != null && n >= -0.1 && n <= 0.125) { "Suerte: entre -0.1 y 0.125" }
        out["luck"] = n.toString()
    }
    if (old.weather != new.weather) out["weather"] = new.weather
    for ((key, label, range) in EXTRAS) {
        val value = new.extras[key] ?: continue
        number(old.extras.getValue(key), value, range, label, "extra:$key")
    }
    out["extra:maxItems"]?.let {
        val size = it.toInt()
        require(size in listOf(12, 24, 36) && size > old.extras.getValue("maxItems").toInt()) {
            "La mochila solo se puede ampliar, a 24 o 36"
        }
    }
    for ((key, label, range) in LOOKS) {
        val value = new.looks[key] ?: continue
        number(old.looks.getValue(key), value, range, label, "look:$key")
    }
    for ((key, hex) in new.colors) if (old.colors[key] != hex) out["color:$key"] = hex
    for (id in new.unlocked - old.unlocked) out["unlock:$id"] = id
    for ((i, level) in new.levels.withIndex()) {
        number(old.levels[i], level, 0..10, SKILLS[i].second, "level:$i")
    }
    for ((name, hearts) in new.hearts) {
        number(old.hearts.getValue(name), hearts, 0..14, "Corazones de $name", "friend:$name")
    }
    for ((before, item) in old.items.zip(new.items)) {
        if (before == item) continue
        val stack = whole(item.stack, 1..999, "Cantidad de ${item.label}")
        out["item:${item.slot}"] = "${item.add ?: ""}|$stack|${item.quality}"
    }
    return out
}

/** Aplica los cambios al guardado principal o a SaveGameInfo (el resumen del menú de carga). */
fun apply(s: SaveFile, changes: Map<String, String>) {
    val player = if (s.root == "SaveGame") "player/" else ""
    fun must(path: String, value: String) {
        // SaveGameInfo es solo un resumen: lo que no tenga, se omite.
        require(s.set(path, value) || s.root != "SaveGame") { "Este guardado no tiene el dato «$path»" }
    }
    for ((key, value) in changes) when (key.substringBefore(':')) {
        "extra" -> if (s.root == "SaveGame") {
            val name = key.substringAfter(':')
            must("player/$name", value)
            if (name == "maxItems") {
                val missing = value.toInt() - s.items().size
                if (missing > 0) require(s.append("items", "<Item xsi:nil=\"true\" />".repeat(missing))) {
                    "No encontré la mochila"
                }
            }
        }
        "look" -> if (s.root == "SaveGame") must("player/${key.substringAfter(':')}", value)
        "color" -> if (s.root == "SaveGame") writeColor(s, key.substringAfter(':'), value)
        "unlock" -> if (s.root == "SaveGame") unlock(s, value)
        "level" -> if (s.root == "SaveGame") {
            val i = key.substringAfter(':').toInt()
            must("player/${SKILLS[i].first}", value)
            must("player/experiencePoints/int#$i", EXPERIENCE[value.toInt()].toString())
        }
        "friend" -> if (s.root == "SaveGame") {
            must("$FRIENDS${key.substringAfter(':')}]$POINTS", (value.toInt() * 250).toString())
        }
        "item" -> if (s.root == "SaveGame") {
            val slot = key.substringAfter(':').toInt()
            val (id, stack, quality) = value.split('|')
            val element = s.items()[slot]
            if (id.isEmpty()) s.setItem(slot, editItem(element, stack, quality))
            else {
                require(readItem(slot, element).empty) { "La casilla ${slot + 1} ya no está vacía" }
                s.setItem(slot, newItem(requireNotNull(Catalog.find(id)) { "Objeto desconocido" }, stack, quality))
            }
        }
        "money", "health", "maxHealth", "stamina", "maxStamina" -> must(player + key, value)
        "year" -> {
            if (s.root == "SaveGame") must("year", value)
            s.set(player + "yearForSaveGame", value)
        }
        "day" -> {
            if (s.root == "SaveGame") must("dayOfMonth", value)
            s.set(player + "dayOfMonthForSaveGame", value)
        }
        "season" -> {
            if (s.root == "SaveGame") must("currentSeason", value)
            s.set(player + "seasonForSaveGame", SEASONS.indexOfFirst { it.first == value }.toString())
        }
        "luck" -> if (s.root == "SaveGame") must("dailyLuck", value)
        "weather" -> if (s.root == "SaveGame") {
            val a = s.set("weatherForTomorrow", value)
            val b = s.set(WEATHER_DEFAULT, value)
            require(a || b) { "Este guardado no tiene el clima de mañana" }
        }
    }
}
