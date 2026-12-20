// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * A folder of the test APK that the app can be given as if the user had
 * chosen it in Android's picker, which is another app and so out of the
 * tests' reach.
 */
class TestFolder(private val context: Context) {
    val tree: Uri = DocumentsContract.buildTreeDocumentUri("com.ishell.app.testfolder.documents", "raiz:")

    fun write(path: String, bytes: ByteArray) = call("write", path, Bundle().apply { putByteArray("bytes", bytes) })

    fun delete(path: String = "") = call("delete", path)

    /** What choosing the folder in the picker does. */
    fun grant() = call("grant", context.packageName)

    private fun call(method: String, argument: String, extras: Bundle? = null) {
        context.contentResolver.call(Uri.parse("content://com.ishell.app.testfolder.control"), method, argument, extras)
    }
}

/** A mono WAV of [seconds] of nothing. */
fun silentWav(seconds: Int = 1): ByteArray {
    val rate = 8_000
    val bytes = rate * seconds * 2
    return ByteBuffer.allocate(44 + bytes).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray()).putInt(36 + bytes).put("WAVEfmt ".toByteArray())
        putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
        put("data".toByteArray()).putInt(bytes)
    }.array()
}
