package com.sergiocant9708.granjaedit

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val TABS = listOf("📊 Estado", "🎒 Mochila", "❤️ Amigos", "⭐ Habilidades", "👕 Aspecto", "🔓 Desbloqueos")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    loaded: Loaded, busy: Boolean, message: String, onBack: () -> Unit, onPoint: (Boolean) -> Unit,
    onSave: (Values, Int?) -> Unit, onExport: () -> Unit, onRestore: (ByteArray) -> Unit
) {
    val context = LocalContext.current
    var v by remember(loaded) { mutableStateOf(loaded.values) }
    var time by remember(loaded) { mutableStateOf(loaded.time) }
    var tab by remember { mutableIntStateOf(0) }
    var menu by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf<(() -> Unit)?>(null) }
    val dirty = v != loaded.values || time != loaded.time
    fun leaving(action: () -> Unit) { if (dirty) discard = action else action() }
    BackHandler { leaving(onBack) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) context.contentResolver.openInputStream(uri)?.use { onRestore(it.readBytes()) }
    }

    discard?.let { action ->
        AlertDialog(
            onDismissRequest = { discard = null },
            title = { Text("¿Descartar cambios?") },
            text = { Text("Todavía no los has guardado.") },
            confirmButton = { TextButton(onClick = { discard = null; action() }) { Text("Descartar") } },
            dismissButton = { TextButton(onClick = { discard = null }) { Text("Seguir editando") } }
        )
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Leaf, titleContentColor = Color.White,
                        navigationIconContentColor = Color.White, actionIconContentColor = Color.White
                    ),
                    navigationIcon = { TextButton(onClick = { leaving(onBack) }) { Text("←", fontSize = 24.sp, color = Color.White) } },
                    title = {
                        Column {
                            Text(loaded.slot.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                            Text(loaded.slot.subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                        }
                    },
                    actions = {
                        TextButton(onClick = { menu = true }) { Text("⋮", fontSize = 24.sp, color = Color.White) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Restaurar una copia") }, onClick = { menu = false; picker.launch(arrayOf("*/*")) })
                            DropdownMenuItem(text = { Text("Exportar partida (.zip)") }, onClick = { menu = false; onExport() })
                        }
                    }
                )
                ScrollableTabRow(selectedTabIndex = tab, edgePadding = 8.dp, containerColor = Color(0xFFF1E2B8)) {
                    TABS.forEachIndexed { i, title -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(title) }) }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        bottomBar = {
            Surface(color = Color(0xFFF1E2B8)) {
                Column(Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
                    if (message.isNotEmpty()) Text(message, Modifier.padding(bottom = 6.dp))
                    Button(onClick = { onSave(v, time) }, enabled = dirty && !busy, modifier = Modifier.fillMaxWidth().height(50.dp)) {
                        Text(if (dirty) "💾  Guardar cambios" else "Sin cambios")
                    }
                }
            }
        }
    ) { padding ->
        key(tab) {
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (loaded.hasManual) {
                    Choices(listOf("manual" to "✋ Guardado manual", "auto" to "🌙 Inicio del día"), if (loaded.manual) "manual" else "auto") {
                        if ((it == "manual") != loaded.manual) leaving { onPoint(it == "manual") }
                    }
                }
                when (tab) {
                    0 -> Status(loaded, v, time, { v = it }, { time = it })
                    1 -> Backpack(v.items) { item -> v = v.copy(items = v.items.map { if (it.slot == item.slot) item else it }) }
                    2 -> Friends(v) { v = it }
                    3 -> Skills(v) { v = it }
                    4 -> Looks(v) { v = it }
                    else -> Unlocks(loaded, v) { v = it }
                }
            }
        }
    }
}

@Composable
private fun Status(loaded: Loaded, v: Values, time: Int?, set: (Values) -> Unit, setTime: (Int) -> Unit) {
    if (time != null) Section("🕕", "Hora") {
        Text(ManualSave.label(time), Modifier.fillMaxWidth(), textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineLarge)
        Slider(
            value = (time / 100 * 6 + time % 100 / 10).toFloat(), valueRange = 36f..156f, steps = 119,
            onValueChange = { val n = Math.round(it); setTime(n / 6 * 100 + n % 6 * 10) }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { setTime(ManualSave.addMinutes(time, -60)) }) { Text("−1 h") }
            Button(onClick = { setTime(600) }, modifier = Modifier.weight(1f)) { Text("Volver a las 6:00") }
            OutlinedButton(onClick = { setTime(ManualSave.addMinutes(time, 60)) }) { Text("+1 h") }
        }
    } else if (!loaded.manual) Section("🕕", "Hora") {
        Text("La hora solo se cambia en el guardado manual. El de inicio del día empieza a las 6:00.")
    }

    Section("💰", "Dinero") {
        Field("Monedas de oro", v.money) { set(v.copy(money = it)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((label, amount) in listOf("+10 000" to 10_000, "+100 000" to 100_000)) OutlinedButton(onClick = {
                set(v.copy(money = ((v.money.toLongOrNull() ?: 0L) + amount).coerceAtMost(99_999_999L).toString()))
            }) { Text(label) }
        }
        for ((key, label, _) in EXTRAS.filter { it.first == "clubCoins" || it.first == "qiGems" }) v.extras[key]?.let { value ->
            Field(label, value) { set(v.copy(extras = v.extras + (key to it))) }
        }
    }

    Section("❤️", "Salud y energía") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field("Salud", v.health, Modifier.weight(1f)) { set(v.copy(health = it)) }
            Field("Máxima", v.maxHealth, Modifier.weight(1f)) { set(v.copy(maxHealth = it)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field("Energía", v.stamina, Modifier.weight(1f)) { set(v.copy(stamina = it)) }
            Field("Máxima", v.maxStamina, Modifier.weight(1f)) { set(v.copy(maxStamina = it)) }
        }
        OutlinedButton(onClick = { set(v.copy(health = v.maxHealth, stamina = v.maxStamina)) }) { Text("Llenar todo") }
    }

    Section("📅", "Fecha") {
        Choices(SEASONS, v.season) { set(v.copy(season = it)) }
        Calendar(v.day) { set(v.copy(day = it)) }
        Field("Año", v.year) { set(v.copy(year = it)) }
        if (v.season != loaded.values.season) Text("Cambiar de estación puede dañar los cultivos.", color = MaterialTheme.colorScheme.error)
    }

    Section("⛅", "Clima de mañana") {
        Choices(weatherOptions(loaded.values.weather), v.weather) { set(v.copy(weather = it)) }
    }

    Section("🍀", "Suerte de hoy") {
        Choices(listOf("-0.1" to "Pésima", "-0.05" to "Mala", "0.0" to "Normal", "0.05" to "Buena", "0.1" to "Excelente"), v.luck) {
            set(v.copy(luck = it))
        }
        Text("Valor actual: ${v.luck}", style = MaterialTheme.typography.bodySmall)
    }
}

private fun icon(item: Item) = when {
    item.add != null -> kindIcon(item.add.substringBefore(':'))
    item.name.endsWith("Axe") && !item.name.endsWith("Pickaxe") -> "🪓"
    item.name.endsWith("Pickaxe") -> "⛏️"
    item.name.endsWith("Hoe") -> "🌱"
    item.name.endsWith("Watering Can") -> "💧"
    item.name == "Scythe" || item.name.endsWith("Sword") -> "🗡️"
    else -> "📦"
}

private fun display(item: Item) = item.name

private fun kindIcon(kind: String) = when (kind) {
    "W" -> "🗡️"; "S" -> "🏹"; "H" -> "🎩"; "B" -> "👢"; "R" -> "💍"; "C" -> "🏭"; else -> "📦"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Backpack(items: List<Item>, onChange: (Item) -> Unit) {
    var open by remember { mutableStateOf<Int?>(null) }
    Section("🎒", "Mochila") {
        Text("Toca una casilla para editarla.")
        for (line in items.chunked(4)) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (item in line) {
                val empty = item.empty && item.add == null
                Card(
                    Modifier.weight(1f).height(84.dp).clickable { open = item.slot },
                    shape = RoundedCornerShape(10.dp), border = BorderStroke(2.dp, Color(0xFFB99562)),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFF6D9A0))
                ) {
                    Column(Modifier.fillMaxSize().padding(2.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                        Text(if (empty) "+" else icon(item), fontSize = 22.sp)
                        if (!empty) {
                            Text(display(item), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 11.sp)
                            if (item.stackable) Text("x${item.stack}", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    val item = items.firstOrNull { it.slot == open } ?: return
    ModalBottomSheet(onDismissRequest = { open = null }) {
        Column(
            (if (item.empty && item.add == null) Modifier else Modifier.verticalScroll(rememberScrollState())).padding(start = 20.dp, end = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when {
                item.empty && item.add == null -> {
                    Text("Agregar a la casilla ${item.slot + 1}", style = MaterialTheme.typography.titleLarge)
                    CatalogPicker { e ->
                        onChange(item.copy(add = e.key, name = e.name, stack = "1", stackable = e.stackable))
                        if (!e.stackable) open = null
                    }
                }
                item.stackable -> {
                    Text(display(item), style = MaterialTheme.typography.titleLarge)
                    Field("Cantidad (1 a 999)", item.stack) { onChange(item.copy(stack = it)) }
                    Choices(listOf("1" to "1", "99" to "99", "999" to "999"), item.stack) { onChange(item.copy(stack = it)) }
                    Text("Calidad")
                    Choices(QUALITIES, item.quality) { onChange(item.copy(quality = it)) }
                    if (item.add != null) TextButton(onClick = {
                        onChange(item.copy(add = null, name = "", stack = "1", quality = "0", stackable = false))
                    }) { Text("No agregar") }
                    Button(onClick = { open = null }, modifier = Modifier.fillMaxWidth()) { Text("Listo") }
                }
                else -> {
                    Text(item.name, style = MaterialTheme.typography.titleLarge)
                    if (item.add == null) Text("Las herramientas, armas y prendas que ya tienes no se editan.")
                    else {
                        TextButton(onClick = { onChange(item.copy(add = null, name = "")) }) { Text("No agregar") }
                        Button(onClick = { open = null }, modifier = Modifier.fillMaxWidth()) { Text("Listo") }
                    }
                }
            }
        }
    }
}

/** Todo el catálogo, por secciones y con buscador. */
@Composable
private fun CatalogPicker(onPick: (CatalogItem) -> Unit) {
    var search by remember { mutableStateOf("") }
    var section by remember { mutableStateOf("Armas") }
    val sections = remember { Catalog.entries.map { it.section }.distinct() }
    OutlinedTextField(
        search, { search = it }, label = { Text("Buscar en todo (nombre en inglés)") },
        singleLine = true, modifier = Modifier.fillMaxWidth()
    )
    if (search.isBlank()) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(sections) { name -> FilterChip(selected = name == section, onClick = { section = name }, label = { Text(name) }) }
    }
    val shown = remember(search, section) {
        if (search.isBlank()) Catalog.entries.filter { it.section == section }
        else Catalog.entries.filter { it.name.contains(search.trim(), ignoreCase = true) }
    }
    Text("${shown.size} objetos", style = MaterialTheme.typography.bodySmall)
    LazyColumn(Modifier.fillMaxWidth().height(380.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items(shown) { e ->
            OutlinedButton(onClick = { onPick(e) }, modifier = Modifier.fillMaxWidth()) {
                Text("${kindIcon(e.kind)}  ${e.name}", Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun Friends(v: Values, set: (Values) -> Unit) {
    if (v.hearts.isEmpty()) {
        Section("❤️", "Amistades") { Text("Todavía no conoces a nadie en esta partida.") }
        return
    }
    Button(onClick = { set(v.copy(hearts = v.hearts.mapValues { maxOf(it.value.toIntOrNull() ?: 0, 10).toString() })) }, modifier = Modifier.fillMaxWidth()) {
        Text("Poner 10 corazones a todos")
    }
    Text("Solo aparecen quienes ya conociste. Sin ramo, los solteros topan en 8; tu pareja, en 14.")
    for ((name, hearts) in v.hearts) Section("🧑‍🌾", "$name · $hearts") {
        val n = hearts.toIntOrNull() ?: 0
        Rating(n, maxOf(10, n, if (n >= 10) 14 else 10), "♥", "♡", Color(0xFFD6336C), "corazones") {
            set(v.copy(hearts = v.hearts + (name to it.toString())))
        }
    }
}

@Composable
private fun Skills(v: Values, set: (Values) -> Unit) {
    val icons = listOf("🌾", "🎣", "🍄", "⛏️", "⚔️")
    Text("Al subir el nivel aquí no se eligen las profesiones de nivel 5 y 10.")
    SKILLS.forEachIndexed { i, skill ->
        Section(icons[i], "${skill.second} · nivel ${v.levels[i]}") {
            Rating(v.levels[i].toIntOrNull() ?: 0, 10, "★", "☆", Wood, "de nivel") { n ->
                set(v.copy(levels = v.levels.mapIndexed { j, old -> if (i == j) n.toString() else old }))
            }
        }
    }
}

@Composable
private fun Looks(v: Values, set: (Values) -> Unit) {
    Section("💇", "Estilo") {
        for ((key, label, range) in LOOKS) v.looks[key]?.let { value ->
            val n = value.toIntOrNull() ?: 0
            fun move(to: Int) = set(v.copy(looks = v.looks + (key to to.toString())))
            Stepper(label.substringBefore(" ("), value,
                { move(if (n <= range.first) range.last else n - 1) },
                { move(if (n >= range.last) range.first else n + 1) })
        }
    }
    for ((key, label) in COLORS) v.colors[key]?.let { hex ->
        Section("🎨", label) { Swatches(hex) { set(v.copy(colors = v.colors + (key to it))) } }
    }
    Section("🗑️", "Mochila y basurero") {
        v.extras["maxItems"]?.let { size ->
            Text("Espacios de la mochila (solo se amplía)")
            val old = minimumSize(v, size)
            Choices(listOf("12" to "12", "24" to "24", "36" to "36").filter { it.first.toInt() >= old }, size) {
                set(v.copy(extras = v.extras + ("maxItems" to it)))
            }
        }
        v.extras["trashCanLevel"]?.let { level ->
            Text("Nivel del basurero")
            Choices((0..4).map { it.toString() to "$it" }, level) { set(v.copy(extras = v.extras + ("trashCanLevel" to it))) }
        }
    }
}

/** La mochila tiene tantas casillas como su tamaño guardado: es el mínimo que se puede elegir. */
private fun minimumSize(v: Values, size: String) = v.items.size.takeIf { it > 0 } ?: size.toIntOrNull() ?: 12

@Composable
private fun Unlocks(loaded: Loaded, v: Values, set: (Values) -> Unit) {
    Text("Solo se puede desbloquear; para deshacer, restaura una copia.")
    for ((title, list) in listOf("Llaves y objetos" to KEYS, "Reparaciones" to REPAIRS, "Recetas" to RECIPES)) {
        Section(if (title == "Recetas") "📜" else if (title == "Reparaciones") "🔨" else "🔑", title) {
            if (title == "Reparaciones") Text("No completan los lotes del centro cívico.")
            val pending = list.map { it.first }.filter { it !in loaded.values.unlocked }
            OutlinedButton(onClick = { set(v.copy(unlocked = v.unlocked + pending)) }) { Text("Marcar todo") }
            for ((id, label) in list) Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = id in v.unlocked, enabled = id !in loaded.values.unlocked,
                    onCheckedChange = { on -> set(v.copy(unlocked = if (on) v.unlocked + id else v.unlocked - id)) }
                )
                Text(label)
            }
        }
    }
}
