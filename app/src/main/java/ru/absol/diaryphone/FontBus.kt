package ru.absol.diaryphone

import android.content.Context
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import java.io.File

/** Свой шрифт, загруженный с телефона. */
object FontBus {
    const val FILE_NAME = "custom_font.ttf"
    private const val MAX_SIZE = 900_000

    val updated = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    private fun file(context: Context) = File(context.filesDir, FILE_NAME)

    fun has(context: Context): Boolean = file(context).exists()

    private fun looksLikeFont(bytes: ByteArray): Boolean {
        if (bytes.size < 1000 || bytes.size > MAX_SIZE) return false
        val magic = bytes.copyOfRange(0, 4)
        val ttf = byteArrayOf(0x00, 0x01, 0x00, 0x00)
        val otto = "OTTO".toByteArray(Charsets.US_ASCII)
        val trueType = "true".toByteArray(Charsets.US_ASCII)
        val collection = "ttcf".toByteArray(Charsets.US_ASCII)
        return magic.contentEquals(ttf) || magic.contentEquals(otto) ||
            magic.contentEquals(trueType) || magic.contentEquals(collection)
    }

    fun save(context: Context, bytes: ByteArray): Boolean {
        if (!looksLikeFont(bytes)) return false
        file(context).writeBytes(bytes)
        updated.tryEmit(Unit)
        return true
    }

    fun delete(context: Context) {
        file(context).delete()
        updated.tryEmit(Unit)
    }

    fun family(context: Context): FontFamily? = try {
        val fontFile = file(context)
        if (fontFile.exists()) FontFamily(Font(fontFile)) else null
    } catch (e: Exception) {
        null
    }
}
