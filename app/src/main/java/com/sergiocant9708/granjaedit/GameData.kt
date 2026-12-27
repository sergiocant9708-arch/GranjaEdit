package com.sergiocant9708.granjaedit

import android.content.Context
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Copia las listas de datos del juego instalado. El APK de una app se puede leer sin permisos. */
object GameData {
    private const val GAME = "com.chucklefish.stardewvalley"

    private fun wanted(name: String) = name.endsWith(".xnb") &&
        ("Content/Data/" in name || ("Content/Strings/" in name && "es-ES" in name))

    fun export(context: Context): String {
        val info = runCatching { context.packageManager.getApplicationInfo(GAME, 0) }.getOrNull()
            ?: error("No encontré Stardew Valley instalado en este celular.")
        val apks = listOf(info.sourceDir) + info.splitSourceDirs.orEmpty()
        val report = StringBuilder()
        val out = ByteArrayOutputStream()
        var count = 0
        ZipOutputStream(out).use { zip ->
            val done = HashSet<String>()
            for (path in apks) {
                report.appendLine("== ${path.substringAfterLast('/')}")
                ZipFile(path).use { apk ->
                    for (entry in apk.entries().asSequence()) {
                        report.appendLine("${entry.name} ${entry.size}")
                        if (!wanted(entry.name) || !done.add(entry.name)) continue
                        zip.putNextEntry(ZipEntry(entry.name))
                        apk.getInputStream(entry).use { it.copyTo(zip) }
                        zip.closeEntry()
                        count++
                    }
                }
            }
            zip.putNextEntry(ZipEntry("lista.txt"))
            zip.write(report.toString().toByteArray())
            zip.closeEntry()
        }
        val name = "datos-del-juego.zip"
        Repository.toDownloads(context, name, out.toByteArray())
        return "Listo ($count archivos). Está en Descargas/GranjaEdit: $name. Envíalo al chat."
    }
}
