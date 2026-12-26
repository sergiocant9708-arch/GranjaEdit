package com.sergiocant9708.granjaedit

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.annotation.Keep
import java.io.File
import java.io.FileNotFoundException
import kotlin.system.exitProcess

/**
 * Se ejecuta en un proceso aparte que arranca iAdb con permisos de «shell».
 * Importante: este proceso no debe usar nada de la interfaz ni de Compose.
 *
 * Regla del proyecto: NUNCA se crean archivos nuevos. Se abre únicamente lo que ya existe, así al guardar se
 * sobrescribe el archivo original con su mismo nombre.
 */
class UserService() : IUserService.Stub() {

    @Keep
    constructor(@Suppress("UNUSED_PARAMETER") context: Context) : this()

    override fun destroy() {
        exitProcess(0)
    }

    override fun exit() {
        destroy()
    }

    private fun checked(path: String?): File {
        val clean = path?.let { Paths.normalize(it) }
            ?: throw IllegalArgumentException("Ruta no permitida: $path")
        return File(clean)
    }

    override fun listDir(path: String?): Array<String> {
        val dir = checked(path)
        val children = dir.listFiles()
            ?: throw IllegalStateException("No se puede leer la carpeta (no existe o Android no deja entrar): ${dir.path}")
        return children.map { Entry.encode(Entry(it.name, it.isDirectory, if (it.isFile) it.length() else 0L)) }
            .toTypedArray()
    }

    override fun getFD(path: String?, mode: Int): ParcelFileDescriptor {
        if (mode and ParcelFileDescriptor.MODE_CREATE != 0) {
            throw IllegalArgumentException("No se permite crear archivos nuevos")
        }
        val file = checked(path)
        if (!file.isFile) throw IllegalStateException("El archivo no existe: ${file.path}")
        return try {
            ParcelFileDescriptor.open(file, mode)
        } catch (e: FileNotFoundException) {
            throw IllegalStateException("Android no dejó abrir el archivo: ${e.message}")
        }
    }

    override fun fileSize(path: String?): Long {
        val file = checked(path)
        return if (file.isFile) file.length() else -1L
    }
}
