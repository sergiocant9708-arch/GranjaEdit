package com.sergiocant9708.granjaedit

import android.content.ContentValues
import android.content.Context
import android.os.Bundle
import android.os.Environment
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private var resumes by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        IadbManager.start()
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Color(0xFF3E7C3A), secondaryContainer = Color(0xFFF4D35E),
                    background = Color(0xFFFBF7EC), surfaceVariant = Color(0xFFF1E6C8)
                )
            ) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { App(resumes) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        IadbManager.evaluate()
        resumes++
    }
}

private class Slot(val path: String, val name: String)
private class Loaded(val slot: Slot, val main: ByteArray, val info: ByteArray?, val values: Values)

private fun prefs(context: Context) = context.getSharedPreferences("carpetas", Context.MODE_PRIVATE)

private fun added(context: Context): Set<String> = prefs(context).getStringSet("lista", emptySet()).orEmpty().toSet()

private fun remember(context: Context, folders: Set<String>) {
    prefs(context).edit().putStringSet("lista", folders).apply()
}

/** Cada carpeta puede ser una partida o contener varias (como «Saves»). */
private fun findSlots(folders: Collection<String>): List<Slot> = folders.flatMap { root ->
    val entries = runCatching { IadbManager.list(root) }.getOrDefault(emptyList())
    val name = root.substringAfterLast('/')
    if (entries.any { !it.isDir && it.name == name }) listOf(Slot(root, name))
    else entries.filter { it.isDir }.map { Slot("$root/${it.name}", it.name) }
}.distinctBy { it.path }

private fun load(slot: Slot): Loaded {
    val files = IadbManager.list(slot.path).filter { !it.isDir }.map { it.name }
    require(slot.name in files) { "No encontré el archivo principal «${slot.name}»" }
    val main = IadbManager.readBytes("${slot.path}/${slot.name}")
    val info = if ("SaveGameInfo" in files) IadbManager.readBytes("${slot.path}/SaveGameInfo") else null
    return Loaded(slot, main, info, readValues(SaveFile.parse(main)))
}

/** Copia en Descargas/GranjaEdit: no se borra aunque desinstales la app. */
private fun backup(context: Context, name: String, bytes: ByteArray) {
    val resolver = context.contentResolver
    val data = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, name)
        put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
        put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/GranjaEdit")
    }
    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, data)
        ?: error("No se pudo crear la copia de seguridad; no se guardó nada")
    resolver.openOutputStream(uri)?.use { it.write(bytes) }
        ?: error("No se pudo escribir la copia de seguridad; no se guardó nada")
}

/** Todos los archivos de la partida en un .zip, para revisar su formato. */
private fun export(context: Context, slot: Slot): String {
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zip ->
        for (file in IadbManager.list(slot.path).filter { !it.isDir }) {
            zip.putNextEntry(ZipEntry(file.name))
            zip.write(IadbManager.readBytes("${slot.path}/${file.name}"))
            zip.closeEntry()
        }
    }
    val name = "partida_${slot.name}_${stamp()}.zip"
    backup(context, name, out.toByteArray())
    return name
}

private fun stamp() = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())

private fun save(context: Context, loaded: Loaded, new: Values): Int {
    val changed = changes(loaded.values, new)
    if (changed.isEmpty()) return 0
    val mainPath = "${loaded.slot.path}/${loaded.slot.name}"
    val infoPath = "${loaded.slot.path}/SaveGameInfo"
    check(IadbManager.readBytes(mainPath).contentEquals(loaded.main)) {
        "La partida cambió mientras la editabas. Cierra el juego y vuelve a abrirla."
    }
    // Primero se preparan los dos archivos: si algo falla, no se escribe ninguno.
    val main = SaveFile.parse(loaded.main).also { apply(it, changed) }.bytes()
    val info = loaded.info?.let { old -> SaveFile.parse(old).also { apply(it, changed) }.bytes() }
    val time = stamp()
    backup(context, "${loaded.slot.name}_$time", loaded.main)
    loaded.info?.let { backup(context, "SaveGameInfo_${loaded.slot.name}_$time", it) }
    IadbManager.overwrite(mainPath, main, loaded.main)
    if (info != null) {
        try {
            IadbManager.overwrite(infoPath, info, loaded.info)
        } catch (t: Throwable) {
            IadbManager.overwrite(mainPath, loaded.main, null)
            throw t
        }
    }
    return changed.size
}

@Composable
private fun App(resumes: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var slots by remember { mutableStateOf(emptyList<Slot>()) }
    var loaded by remember { mutableStateOf<Loaded?>(null) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val status = IadbManager.status
    var folders by remember { mutableStateOf(added(context)) }
    var browsing by remember { mutableStateOf(false) }

    suspend fun refresh() {
        slots = withContext(Dispatchers.IO) { findSlots(Paths.ROOTS + folders) }
    }

    fun run(work: suspend () -> Unit) {
        if (busy) return
        busy = true
        message = ""
        scope.launch {
            try {
                work()
            } catch (t: Throwable) {
                message = t.message ?: t.javaClass.simpleName
            }
            busy = false
        }
    }

    LaunchedEffect(status, resumes) {
        if (status == IadbStatus.READY) refresh()
    }
    BackHandler(loaded != null) { loaded = null; message = "" }

    if (browsing && status == IadbStatus.READY) {
        FolderBrowser(
            onClose = { browsing = false },
            onPick = { path ->
                folders = folders + path
                remember(context, folders)
                browsing = false
                run {
                    refresh()
                    if (withContext(Dispatchers.IO) { findSlots(listOf(path)) }.isEmpty()) {
                        message = "Agregué la carpeta, pero no veo partidas dentro."
                    }
                }
            }
        )
        return
    }

    Column(
        Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("GranjaEdit", style = MaterialTheme.typography.headlineMedium)
        if (message.isNotEmpty()) Card(Modifier.fillMaxWidth()) { Text(message, Modifier.padding(16.dp)) }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())

        val current = loaded
        if (current == null) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(status.label, style = MaterialTheme.typography.titleMedium)
                    Text(IadbManager.detail)
                    if (status != IadbStatus.READY) {
                        Button(onClick = { IadbManager.requestPermission() }) { Text("Dar permiso") }
                        OutlinedButton(onClick = {
                            if (!IadbManager.openIadbApp(context)) message = "iAdb no está instalada en este celular."
                        }) { Text("Abrir iAdb") }
                        TextButton(onClick = { IadbManager.evaluate() }) { Text("Reintentar") }
                    }
                }
            }
            if (status == IadbStatus.READY) {
                Text("Cierra el juego antes de editar.")
                if (slots.isEmpty()) Text("No encontré partidas. Juega al menos un día para que se cree el guardado.")
                for (slot in slots) Button(
                    onClick = { run { loaded = withContext(Dispatchers.IO) { load(slot) } } },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(slot.name.substringBeforeLast('_')) }
                Button(onClick = { message = ""; browsing = true }, modifier = Modifier.fillMaxWidth()) { Text("Agregar carpeta de partidas") }
                for (folder in folders) {
                    Text(folder.removePrefix(Paths.STORAGE + "/"))
                    TextButton(onClick = {
                        folders = folders - folder
                        remember(context, folders)
                        run { refresh() }
                    }) { Text("Quitar esta carpeta") }
                }
                TextButton(onClick = { run { refresh() } }) { Text("Actualizar lista") }
            }
        } else {
            key(current) {
                Editor(
                    current, busy,
                    onBack = { loaded = null; message = "" },
                    onSave = { new ->
                        run {
                            val (count, fresh) = withContext(Dispatchers.IO) { save(context, current, new) to load(current.slot) }
                            loaded = fresh
                            message = if (count == 0) "No cambiaste nada."
                            else "Guardado. La copia anterior quedó en Descargas/GranjaEdit."
                        }
                    },
                    onExport = {
                        run {
                            val name = withContext(Dispatchers.IO) { export(context, current.slot) }
                            message = "Copia lista en Descargas/GranjaEdit: $name"
                        }
                    },
                    onRestore = { bytes ->
                        run {
                            withContext(Dispatchers.IO) {
                                val copy = SaveFile.parse(bytes)
                                require(copy.root == "SaveGame") { "Elige la copia del archivo principal, no la de SaveGameInfo." }
                                val path = "${current.slot.path}/${current.slot.name}"
                                val now = IadbManager.readBytes(path)
                                require(copy.get("uniqueIDForThisGame") == SaveFile.parse(now).get("uniqueIDForThisGame")) {
                                    "Esa copia es de otra partida."
                                }
                                backup(context, "${current.slot.name}_${stamp()}", now)
                                IadbManager.overwrite(path, bytes, now)
                            }
                            loaded = withContext(Dispatchers.IO) { load(current.slot) }
                            message = "Copia restaurada."
                        }
                    }
                )
            }
        }
    }
}

/** Explorador propio: el selector de Android no deja entrar a Android/data. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FolderBrowser(onClose: () -> Unit, onPick: (String) -> Unit) {
    var path by remember { mutableStateOf(Paths.STORAGE) }
    var names by remember { mutableStateOf(emptyList<String>()) }
    var error by remember { mutableStateOf("") }
    var typed by remember { mutableStateOf(Paths.STORAGE) }

    fun up() {
        if (path == Paths.STORAGE) onClose() else path = path.substringBeforeLast('/')
    }
    BackHandler { up() }
    LaunchedEffect(path) {
        typed = path
        names = emptyList()
        error = ""
        try {
            names = withContext(Dispatchers.IO) { IadbManager.list(path) }.filter { it.isDir }.map { it.name }.sorted()
        } catch (t: Throwable) {
            error = t.message ?: t.javaClass.simpleName
        }
    }

    LazyColumn(Modifier.safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Elegir carpeta", style = MaterialTheme.typography.headlineSmall)
                OutlinedTextField(typed, { typed = it }, label = { Text("Ruta") }, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = {
                    val clean = Paths.normalize(typed.trim())
                    if (clean == null) error = "La ruta debe empezar por ${Paths.STORAGE}" else path = clean
                }) { Text("Ir a esta ruta") }
                Button(onClick = { onPick(path) }, modifier = Modifier.fillMaxWidth()) { Text("Usar esta carpeta") }
                OutlinedButton(onClick = { up() }, modifier = Modifier.fillMaxWidth()) { Text("Subir un nivel") }
                TextButton(onClick = onClose) { Text("Cancelar") }
                if (error.isNotEmpty()) Text(error)
            }
        }
        items(names) { name ->
            Card(onClick = { path = "$path/$name" }, modifier = Modifier.fillMaxWidth()) {
                Text(name, Modifier.padding(16.dp))
            }
        }
    }
}

@Composable
private fun Editor(loaded: Loaded, busy: Boolean, onBack: () -> Unit, onSave: (Values) -> Unit, onExport: () -> Unit, onRestore: (ByteArray) -> Unit) {
    val context = LocalContext.current
    var v by remember { mutableStateOf(loaded.values) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) context.contentResolver.openInputStream(uri)?.use { onRestore(it.readBytes()) }
    }

    var tab by remember { mutableIntStateOf(0) }

    TextButton(onClick = onBack) { Text("Volver a mis partidas") }
    ScrollableTabRow(selectedTabIndex = tab, edgePadding = 0.dp) {
        listOf("Estado", "Inventario", "Amistades", "Habilidades", "Apariencia", "Desbloqueos").forEachIndexed { i, title ->
            Tab(selected = tab == i, onClick = { tab = i }, text = { Text(title) })
        }
    }
    when (tab) {
    1 -> Inventory(v.items) { item -> v = v.copy(items = v.items.map { if (it.slot == item.slot) item else it }) }
    2 -> {
        if (v.hearts.isEmpty()) Text("Todavía no conoces a nadie en esta partida.")
        else Text("Solo aparecen quienes ya conociste. Sin ramo, los solteros topan en 8; tu pareja, en 14.")
        if (v.hearts.isNotEmpty()) Button(onClick = {
            v = v.copy(hearts = v.hearts.mapValues { maxOf(it.value.toIntOrNull() ?: 0, 10).toString() })
        }) { Text("Poner 10 corazones a todos") }
        for ((name, hearts) in v.hearts) Field("$name (corazones)", hearts) { v = v.copy(hearts = v.hearts + (name to it)) }
    }
    3 -> {
        Text("Nivel de 0 a 10. Al subirlo aquí no se eligen las profesiones de nivel 5 y 10.")
        SKILLS.forEachIndexed { i, skill ->
            Field(skill.second, v.levels[i]) { new -> v = v.copy(levels = v.levels.mapIndexed { j, old -> if (i == j) new else old }) }
        }
    }
    4 -> {
        for ((key, label, range) in LOOKS) v.looks[key]?.let { value ->
            Field("$label (${range.first} a ${range.last})", value, KeyboardType.Text) { v = v.copy(looks = v.looks + (key to it)) }
        }
        for ((key, label) in COLORS) v.colors[key]?.let { hex ->
            Text("$label: $hex", style = MaterialTheme.typography.titleMedium)
            Choices(PALETTE, hex) { v = v.copy(colors = v.colors + (key to it)) }
        }
    }
    5 -> {
        Text("Solo se puede desbloquear; para deshacer, restaura una copia.")
        Text("Las reparaciones no completan los lotes del centro cívico.")
        for ((title, list) in listOf("Llaves y objetos" to KEYS, "Reparaciones" to REPAIRS, "Recetas" to RECIPES)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            val pending = list.map { it.first }.filter { it !in loaded.values.unlocked }
            TextButton(onClick = { v = v.copy(unlocked = v.unlocked + pending) }) { Text("Marcar todo") }
            for ((id, label) in list) Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = id in v.unlocked, enabled = id !in loaded.values.unlocked,
                    onCheckedChange = { on -> v = v.copy(unlocked = if (on) v.unlocked + id else v.unlocked - id) }
                )
                Text(label)
            }
        }
    }
    else -> {
    Text("Dinero", style = MaterialTheme.typography.titleLarge)
    Field("Monedas de oro", v.money) { v = v.copy(money = it) }

    for ((key, label, range) in EXTRAS) v.extras[key]?.let { value ->
        val hint = if (key == "maxItems") "12, 24 o 36" else "${range.first} a ${range.last}"
        Field("$label ($hint)", value) { v = v.copy(extras = v.extras + (key to it)) }
    }

    Text("Salud y energía", style = MaterialTheme.typography.titleLarge)
    Field("Salud", v.health) { v = v.copy(health = it) }
    Field("Salud máxima", v.maxHealth) { v = v.copy(maxHealth = it) }
    Field("Energía", v.stamina) { v = v.copy(stamina = it) }
    Field("Energía máxima", v.maxStamina) { v = v.copy(maxStamina = it) }

    Text("Fecha", style = MaterialTheme.typography.titleLarge)
    Text("Cambiar de estación puede dañar los cultivos.")
    Field("Año", v.year) { v = v.copy(year = it) }
    Choices(SEASONS, v.season) { v = v.copy(season = it) }
    Field("Día (1 a 28)", v.day) { v = v.copy(day = it) }

    Text("Clima de mañana", style = MaterialTheme.typography.titleLarge)
    Choices(weatherOptions(loaded.values.weather), v.weather) { v = v.copy(weather = it) }

    Text("Suerte de hoy", style = MaterialTheme.typography.titleLarge)
    Field("De -0.1 (pésima) a 0.1 (excelente)", v.luck, KeyboardType.Text) { v = v.copy(luck = it) }
    }
    }

    Button(onClick = { onSave(v) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Guardar cambios") }
    OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
        Text("Restaurar una copia")
    }
    OutlinedButton(onClick = onExport, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
        Text("Exportar partida (.zip)")
    }
}

@Composable
private fun Inventory(items: List<Item>, onChange: (Item) -> Unit) {
    for (item in items) Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val number = item.slot + 1
            when {
                item.empty && item.add == null -> {
                    var open by remember { mutableStateOf(false) }
                    TextButton(onClick = { open = true }) { Text("Casilla $number vacía: agregar") }
                    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                        for (r in RESOURCES) DropdownMenuItem(text = { Text(r.label) }, onClick = {
                            open = false
                            onChange(item.copy(add = r.id, name = r.label, stack = "1"))
                        })
                    }
                }
                item.stackable || item.add != null -> {
                    Text("$number. ${item.name}", style = MaterialTheme.typography.titleMedium)
                    Field("Cantidad (1 a 999)", item.stack) { onChange(item.copy(stack = it)) }
                    Choices(QUALITIES, item.quality) { onChange(item.copy(quality = it)) }
                    if (item.add != null) TextButton(onClick = {
                        onChange(item.copy(add = null, name = "", stack = "1", quality = "0"))
                    }) { Text("No agregar") }
                }
                else -> Text("$number. ${item.name} (no se edita)")
            }
        }
    }
}

@Composable
private fun Field(label: String, value: String, type: KeyboardType = KeyboardType.Number, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = type), modifier = Modifier.fillMaxWidth()
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choices(options: List<Pair<String, String>>, selected: String, onPick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((value, label) in options) FilterChip(selected = value == selected, onClick = { onPick(value) }, label = { Text(label) })
    }
}
