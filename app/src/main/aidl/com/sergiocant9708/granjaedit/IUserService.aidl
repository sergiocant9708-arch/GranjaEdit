// Servicio que iAdb arranca con permisos de «shell» para tocar carpetas como Android/data.
// Todos los métodos llevan número explícito. destroy() = 57320 lo reserva iAdb: no cambiarlo.
package com.sergiocant9708.granjaedit;

import android.os.ParcelFileDescriptor;

interface IUserService {
    void destroy() = 57320;

    void exit() = 1;

    // Lista una carpeta. Cada elemento: «d» o «f», tabulador, tamaño, tabulador, nombre.
    String[] listDir(String path) = 2;

    // Abre un archivo que YA existe. Nunca crea archivos nuevos.
    ParcelFileDescriptor getFD(String path, int mode) = 3;

    // Tamaño del archivo o -1 si no existe.
    long fileSize(String path) = 4;
}
