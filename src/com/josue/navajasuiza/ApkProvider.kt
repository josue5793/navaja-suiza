package com.josue.navajasuiza

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/**
 * Sirve el APK descargado por el actualizador al instalador de Android
 * mediante content://, sin depender de AndroidX FileProvider.
 * Solo expone un archivo fijo dentro del almacenamiento privado de la app.
 */
class ApkProvider : ContentProvider() {

    companion object {
        const val AUTORIDAD = "com.josue.navajasuiza.apk"
        const val NOMBRE_ARCHIVO = "actualizacion.apk"
        fun uri(): Uri = Uri.parse("content://$AUTORIDAD/$NOMBRE_ARCHIVO")
    }

    private fun archivo(): File = File(context!!.filesDir, NOMBRE_ARCHIVO)

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String = "application/vnd.android.package-archive"

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val f = archivo()
        if (!f.exists()) throw FileNotFoundException("Sin actualización descargada")
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val f = archivo()
        val cursor = MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE))
        cursor.addRow(arrayOf<Any>(NOMBRE_ARCHIVO, if (f.exists()) f.length() else 0L))
        return cursor
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?,
                        selectionArgs: Array<out String>?): Int = 0
}
