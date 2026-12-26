package com.sergiocant9708.granjaedit

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.iadb.Iadb

enum class IadbStatus(val label: String) {
    /** iAdb no está activo (o no instalado): todavía no llegó su conexión. */
    WAITING_SERVER("iAdb no está activo"),
    /** iAdb está activo, pero falta que le des permiso a esta aplicación. */
    NEEDS_PERMISSION("Falta el permiso en iAdb"),
    /** Permiso concedido; se está preparando el acceso a las carpetas. */
    CONNECTING("Conectando con iAdb…"),
    /** Listo para leer y sobrescribir archivos. */
    READY("Conectado con iAdb"),
    /** El usuario rechazó el permiso en iAdb. */
    DENIED("Permiso rechazado en iAdb")
}

/**
 * Puente con la aplicación iAdb (com.iadb.helper). Solo hace falta que iAdb esté iniciado (depuración inalámbrica
 * activada desde iAdb) y que le concedas el permiso a esta app una vez.
 */
object IadbManager {
    const val IADB_PACKAGE = "com.iadb.helper"
    private const val REQUEST_CODE = 4107

    var status by mutableStateOf(IadbStatus.WAITING_SERVER)
        private set
    var detail by mutableStateOf("Abre iAdb, inicia el servicio y vuelve aquí.")
        private set

    @Volatile private var service: IUserService? = null
    private var args: Iadb.UserServiceArgs? = null
    private var connection: ServiceConnection? = null
    private var started = false

    private val onBinderReceived = Iadb.OnBinderReceivedListener { evaluate() }

    private val onBinderDead = Iadb.OnBinderDeadListener {
        service = null
        connection = null
        args = null
        status = IadbStatus.WAITING_SERVER
        detail = "iAdb se detuvo. Vuelve a iniciarlo."
    }

    private val onPermissionResult = Iadb.OnRequestPermissionResultListener { _, grantResult ->
        if (grantResult == PackageManager.PERMISSION_GRANTED) {
            bind()
        } else {
            status = IadbStatus.DENIED
            detail = "Rechazaste el permiso. Pulsa «Dar permiso» para intentarlo de nuevo."
        }
    }

    /** Llamar una vez al abrir la app. Es seguro repetirlo. */
    fun start() {
        if (started) return
        started = true
        Iadb.addBinderReceivedListenerSticky(onBinderReceived)
        Iadb.addBinderDeadListener(onBinderDead)
        Iadb.addRequestPermissionResultListener(onPermissionResult)
        evaluate()
    }

    /** Vuelve a comprobar el estado (por ejemplo al regresar desde iAdb). */
    fun evaluate() {
        if (service != null && connection != null) {
            status = IadbStatus.READY
            return
        }
        if (!Iadb.pingBinder()) {
            status = IadbStatus.WAITING_SERVER
            detail = "Abre iAdb, inicia el servicio y vuelve aquí."
            return
        }
        try {
            if (Iadb.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                bind()
            } else {
                status = IadbStatus.NEEDS_PERMISSION
                detail = "Pulsa «Dar permiso» y acepta en iAdb."
            }
        } catch (t: Throwable) {
            status = IadbStatus.WAITING_SERVER
            detail = "No se pudo hablar con iAdb: ${t.message ?: t.javaClass.simpleName}"
        }
    }

    fun requestPermission() {
        try {
            if (!Iadb.pingBinder()) {
                status = IadbStatus.WAITING_SERVER
                detail = "Primero inicia el servicio en iAdb."
                return
            }
            if (Iadb.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                bind()
            } else {
                Iadb.requestPermission(REQUEST_CODE)
                detail = "Acepta la solicitud que aparece en iAdb."
            }
        } catch (t: Throwable) {
            detail = "No se pudo pedir el permiso: ${t.message ?: t.javaClass.simpleName}"
        }
    }

    /** Abre la aplicación iAdb. Devuelve false si no está instalada. */
    fun openIadbApp(context: Context): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(IADB_PACKAGE) ?: return false
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }

    private fun bind() {
        if (service != null && connection != null) {
            status = IadbStatus.READY
            return
        }
        if (connection != null) return // ya se está conectando
        status = IadbStatus.CONNECTING
        detail = "Iniciando el servicio de archivos…"
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                if (binder != null && binder.pingBinder()) {
                    service = IUserService.Stub.asInterface(binder)
                    status = IadbStatus.READY
                    detail = "Listo para leer y sobrescribir archivos."
                } else {
                    service = null
                    status = IadbStatus.CONNECTING
                    detail = "iAdb no devolvió el servicio. Reintenta."
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                service = null
                connection = null
                status = IadbStatus.WAITING_SERVER
                detail = "Se perdió la conexión con iAdb."
            }
        }
        val serviceArgs = Iadb.UserServiceArgs(ComponentName(BuildConfig.APPLICATION_ID, UserService::class.java.name))
            .daemon(false)
            .processNameSuffix("service")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
        connection = conn
        args = serviceArgs
        try {
            Iadb.bindUserService(serviceArgs, conn)
        } catch (t: Throwable) {
            connection = null
            args = null
            status = IadbStatus.WAITING_SERVER
            detail = "No se pudo iniciar el servicio: ${t.message ?: t.javaClass.simpleName}"
        }
    }

    // ------------------------------------------------------------------ operaciones de archivos (llamar fuera del hilo principal)

    private fun requireService(): IUserService =
        service ?: throw IllegalStateException("iAdb no está conectado. Revisa el estado arriba.")

    fun list(path: String): List<Entry> {
        val lines = requireService().listDir(path)
        return lines.mapNotNull { Entry.decode(it) }
    }

    fun readBytes(path: String): ByteArray {
        val pfd = requireService().getFD(path, ParcelFileDescriptor.MODE_READ_ONLY)
            ?: throw IllegalStateException("iAdb no abrió el archivo.")
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes() }
    }

    /**
     * Sobrescribe el archivo ORIGINAL (mismo nombre, misma carpeta) sin crear ningún archivo nuevo.
     * Después lo vuelve a leer para comprobar que quedó exactamente igual. Si algo falla intenta restaurar
     * el contenido anterior ([previous]).
     */
    fun overwrite(path: String, bytes: ByteArray, previous: ByteArray?) {
        val svc = requireService()
        try {
            val pfd = svc.getFD(path, ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_TRUNCATE)
                ?: throw IllegalStateException("iAdb no abrió el archivo para escribir.")
            ParcelFileDescriptor.AutoCloseOutputStream(pfd).use { out ->
                out.write(bytes)
                out.flush()
                runCatching { out.fd.sync() }
            }
            val written = readBytes(path)
            if (!written.contentEquals(bytes)) {
                throw IllegalStateException("Al releer el archivo no coincide con lo guardado (${written.size} de ${bytes.size} bytes).")
            }
        } catch (t: Throwable) {
            if (previous != null) {
                runCatching {
                    val pfd = svc.getFD(path, ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_TRUNCATE)
                    ParcelFileDescriptor.AutoCloseOutputStream(pfd).use { it.write(previous); it.flush() }
                }
            }
            throw t
        }
    }
}
