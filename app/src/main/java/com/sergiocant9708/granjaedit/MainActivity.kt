package com.sergiocant9708.granjaedit

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private var resumes by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        IadbManager.start()
        Catalog.load(assets.open("catalogo.tsv").bufferedReader().use { it.readText() })
        setContent {
            GranjaTheme {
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

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun App(resumes: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var slots by remember { mutableStateOf(emptyList<Slot>()) }
    var loaded by remember { mutableStateOf<Loaded?>(null) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var folders by remember { mutableStateOf(Repository.folders(context)) }
    var browsing by remember { mutableStateOf(false) }
    val status = IadbManager.status

    suspend fun refresh() {
        slots = withContext(Dispatchers.IO) { Repository.findSlots(Paths.ROOTS + folders) }
    }

    fun task(work: suspend () -> Unit) {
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

    suspend fun open(slot: Slot, manual: Boolean?) {
        loaded = withContext(Dispatchers.IO) { Repository.load(slot, manual) }
    }

    LaunchedEffect(status, resumes) {
        if (status == IadbStatus.READY) refresh()
    }

    val current = loaded
    if (current != null) {
        EditorScreen(
            current, busy, message,
            onBack = { loaded = null; message = ""; task { refresh() } },
            onPoint = { manual -> task { open(current.slot, manual) } },
            onSave = { values, time ->
                task {
                    val saved = withContext(Dispatchers.IO) { Repository.save(context, current, values, time) }
                    open(current.slot, current.manual)
                    message = if (saved) "✅ Guardado. La copia anterior está en Descargas/GranjaEdit." else "No cambiaste nada."
                }
            },
            onExport = {
                task {
                    val name = withContext(Dispatchers.IO) { Repository.export(context, current.slot) }
                    message = "Copia lista en Descargas/GranjaEdit: $name"
                }
            },
            onRestore = { bytes ->
                task {
                    withContext(Dispatchers.IO) { Repository.restore(context, current, bytes) }
                    open(current.slot, current.manual)
                    message = "✅ Copia restaurada."
                }
            }
        )
        return
    }

    if (browsing && status == IadbStatus.READY) {
        FolderBrowser(
            onClose = { browsing = false },
            onPick = { path ->
                folders = folders + path
                Repository.remember(context, folders)
                browsing = false
                task {
                    refresh()
                    if (withContext(Dispatchers.IO) { Repository.findSlots(listOf(path)) }.isEmpty()) {
                        message = "Agregué la carpeta, pero no veo partidas dentro."
                    }
                }
            }
        )
        return
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Column(
            Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xFF2F6B35), Color(0xFF6BA539))))
                .statusBarsPadding().padding(24.dp)
        ) {
            Text("🌱 GranjaEdit", style = MaterialTheme.typography.headlineLarge, color = Color.White, fontWeight = FontWeight.Bold)
            Text("Edita tu granja de Stardew Valley", color = Color.White)
        }
        Column(Modifier.navigationBarsPadding().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (message.isNotEmpty()) Section("ℹ️", "Aviso") { Text(message) }
            Section("📦", "Objetos del juego") {
                Text("Copia las listas de objetos de tu juego para que el editor pueda tenerlos todos.")
                Button(onClick = {
                    task { message = withContext(Dispatchers.IO) { GameData.export(context) } }
                }, modifier = Modifier.fillMaxWidth()) { Text("Exportar datos del juego") }
            }
            if (status != IadbStatus.READY) {
                Section("🔌", status.label) {
                    Text(IadbManager.detail)
                    Button(onClick = { IadbManager.requestPermission() }, modifier = Modifier.fillMaxWidth()) { Text("Dar permiso") }
                    OutlinedButton(onClick = {
                        if (!IadbManager.openIadbApp(context)) message = "iAdb no está instalada en este celular."
                    }, modifier = Modifier.fillMaxWidth()) { Text("Abrir iAdb") }
                    TextButton(onClick = { IadbManager.evaluate() }) { Text("Reintentar") }
                }
            } else {
                Text("✅ Conectado con iAdb. Cierra el juego antes de editar.")
                if (slots.isEmpty()) Section("🌾", "Sin partidas") {
                    Text("No encontré partidas. Agrega tu carpeta de guardados.")
                }
                for (slot in slots) Card(
                    onClick = { task { open(slot, null) } }, modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFFE29A))
                ) {
                    Column(Modifier.padding(18.dp)) {
                        Text("🏡 ${slot.title}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(slot.subtitle)
                    }
                }
                Button(onClick = { message = ""; browsing = true }, modifier = Modifier.fillMaxWidth()) { Text("📁 Agregar carpeta de partidas") }
                for (folder in folders) Section("📁", "Carpeta agregada") {
                    Text(folder.removePrefix(Paths.STORAGE + "/"))
                    TextButton(onClick = {
                        folders = folders - folder
                        Repository.remember(context, folders)
                        task { refresh() }
                    }) { Text("Quitar esta carpeta") }
                }
                TextButton(onClick = { task { refresh() } }) { Text("Actualizar lista") }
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
