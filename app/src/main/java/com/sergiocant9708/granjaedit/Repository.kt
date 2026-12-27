package com.sergiocant9708.granjaedit

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class Slot(val path: String, val name: String, val title: String, val subtitle: String)

/** Una partida abierta en uno de sus puntos de guardado. */
class Loaded(
    val slot: Slot, val manual: Boolean, val hasManual: Boolean, val main: ByteArray, val info: ByteArray?,
    val extra: ByteArray?, val values: Values, val time: Int?
) {
    val fileName get() = if (manual) slot.name + ManualSave.SUFFIX else slot.name
}

object Repository {
    private fun prefs(context: Context) = context.getSharedPreferences("carpetas", Context.MODE_PRIVATE)

    fun folders(context: Context): Set<String> = prefs(context).getStringSet("lista", emptySet()).orEmpty().toSet()

    fun remember(context: Context, folders: Set<String>) {
        prefs(context).edit().putStringSet("lista", folders).apply()
    }

    /** Cada carpeta puede ser una partida o contener varias (como «Saves»). */
    fun findSlots(folders: Collection<String>): List<Slot> = folders.flatMap { root ->
        val entries = runCatching { IadbManager.list(root) }.getOrDefault(emptyList())
        val name = root.substringAfterLast('/')
        if (entries.any { !it.isDir && it.name == name }) listOf(slot(root, name))
        else entries.filter { it.isDir }.map { slot("$root/${it.name}", it.name) }
    }.distinctBy { it.path }

    private fun slot(path: String, name: String): Slot {
        val info = runCatching { SaveFile.parse(IadbManager.readBytes("$path/SaveGameInfo")) }.getOrNull()
        val farmer = info?.get("name") ?: name.substringBeforeLast('_')
        val season = info?.get("seasonForSaveGame")?.toIntOrNull()?.let { SEASONS.getOrNull(it)?.second }
        val date = if (season == null) "" else
            "Día ${info.get("dayOfMonthForSaveGame")} de $season, año ${info.get("yearForSaveGame")}"
        val money = info?.get("money")?.let { "$it de oro" }.orEmpty()
        val farm = info?.get("farmName")?.let { " · Granja $it" }.orEmpty()
        return Slot(path, name, farmer + farm, listOf(date, money).filter { it.isNotEmpty() }.joinToString(" · "))
    }

    /** [manual] null: abre el guardado manual si existe. */
    fun load(slot: Slot, manual: Boolean?): Loaded {
        val files = IadbManager.list(slot.path).filter { !it.isDir }.map { it.name }.toSet()
        fun read(name: String) = IadbManager.readBytes("${slot.path}/$name")
        val hasManual = slot.name + ManualSave.SUFFIX in files && ManualSave.FILE in files
        val useManual = hasManual && manual != false
        val name = if (useManual) slot.name + ManualSave.SUFFIX else slot.name
        require(name in files) { "No encontré el archivo «$name»" }
        val main = read(name)
        val info = if ("SaveGameInfo" in files) read("SaveGameInfo") else null
        val extra = if (useManual) read(ManualSave.FILE) else null
        return Loaded(
            slot, useManual, hasManual, main, info, extra,
            readValues(SaveFile.parse(main)), extra?.let { ManualSave.readTime(it) }
        )
    }

    /** Copia en Descargas/GranjaEdit: no se borra aunque desinstales la app. */
    private fun backup(context: Context, name: String, bytes: ByteArray) = toDownloads(context, name, bytes)

    fun toDownloads(context: Context, name: String, bytes: ByteArray) {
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

    private fun stamp() = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())

    /** Guarda los cambios. Devuelve false si no había ninguno. */
    fun save(context: Context, loaded: Loaded, new: Values, time: Int?): Boolean {
        val changed = changes(loaded.values, new)
        val newTime = time?.takeIf { it != loaded.time }
        if (changed.isEmpty() && newTime == null) return false
        fun path(name: String) = "${loaded.slot.path}/$name"
        check(IadbManager.readBytes(path(loaded.fileName)).contentEquals(loaded.main)) {
            "La partida cambió mientras la editabas. Cierra el juego y vuelve a abrirla."
        }
        // Primero se prepara todo: si algo falla, no se escribe nada.
        class Write(val name: String, val old: ByteArray, val new: ByteArray)
        val writes = ArrayList<Write>()
        if (changed.isNotEmpty()) {
            writes += Write(loaded.fileName, loaded.main, SaveFile.parse(loaded.main).also { apply(it, changed) }.bytes())
            loaded.info?.let { old ->
                writes += Write("SaveGameInfo", old, SaveFile.parse(old).also { apply(it, changed) }.bytes())
            }
        }
        if (newTime != null) {
            val old = checkNotNull(loaded.extra) { "Este guardado no tiene hora" }
            writes += Write(ManualSave.FILE, old, ManualSave.writeTime(old, newTime))
        }
        val time0 = stamp()
        for (w in writes) backup(context, "${loaded.slot.name}_${time0}_${w.name}", w.old)
        val done = ArrayList<Write>()
        try {
            for (w in writes) {
                IadbManager.overwrite(path(w.name), w.new, w.old)
                done += w
            }
        } catch (t: Throwable) {
            for (w in done) runCatching { IadbManager.overwrite(path(w.name), w.old, null) }
            throw t
        }
        return true
    }

    fun restore(context: Context, loaded: Loaded, bytes: ByteArray) {
        val copy = SaveFile.parse(bytes)
        require(copy.root == "SaveGame") { "Elige la copia de la partida, no SaveGameInfo ni BACKUP_SAVE." }
        val path = "${loaded.slot.path}/${loaded.fileName}"
        val now = IadbManager.readBytes(path)
        require(copy.get("uniqueIDForThisGame") == SaveFile.parse(now).get("uniqueIDForThisGame")) {
            "Esa copia es de otra partida."
        }
        backup(context, "${loaded.slot.name}_${stamp()}_${loaded.fileName}", now)
        IadbManager.overwrite(path, bytes, now)
    }

    /** Todos los archivos de la partida en un .zip. */
    fun export(context: Context, slot: Slot): String {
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
}
