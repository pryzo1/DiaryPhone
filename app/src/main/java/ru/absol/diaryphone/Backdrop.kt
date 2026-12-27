package ru.absol.diaryphone

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import java.io.ByteArrayOutputStream
import java.io.File

private const val FILE_NAME = "backdrop.jpg"
private const val MAX_SIZE = 1440

data class BackdropOption(val id: String, val name: String)

object StockBackdrops {
    const val DEFAULT = "gradient"

    val all = listOf(
        BackdropOption("gradient", "Градиент"),
        BackdropOption("aurora", "Сияние"),
        BackdropOption("waves", "Волны"),
        BackdropOption("rays", "Лучи"),
        BackdropOption("none", "Без фона")
    )

    fun nameOf(id: String): String = all.firstOrNull { it.id == id }?.name ?: "Своё фото"
}

/** Старые фоны («Круги», «Точки», «Сетка») заменены на «Градиент» по умолчанию. */
fun normalizeBackdropId(id: String?): String = when (val value = id?.trim().orEmpty()) {
    "", "rings", "dots", "grid" -> StockBackdrops.DEFAULT
    else -> value
}

object BackdropBus {
    val updated = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
}

private fun backdropFile(context: Context) = File(context.filesDir, FILE_NAME)

/** Сжимаем изображение, чтобы фон быстро загружался и не занимал много памяти. */
fun prepareBackdrop(bytes: ByteArray): ByteArray? {
    val original = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
    val scale = minOf(1f, MAX_SIZE.toFloat() / maxOf(original.width, original.height))
    val bitmap = if (scale < 1f) {
        Bitmap.createScaledBitmap(
            original,
            (original.width * scale).toInt().coerceAtLeast(1),
            (original.height * scale).toInt().coerceAtLeast(1),
            true
        )
    } else original
    val output = ByteArrayOutputStream()
    bitmap.compress(Bitmap.CompressFormat.JPEG, 80, output)
    return output.toByteArray()
}

fun saveBackdropBytes(context: Context, bytes: ByteArray): Boolean {
    val prepared = prepareBackdrop(bytes) ?: return false
    backdropFile(context).writeBytes(prepared)
    BackdropBus.updated.tryEmit(Unit)
    return true
}

fun saveBackdropUri(context: Context, uri: Uri): Boolean {
    val bytes = try {
        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
    } catch (e: Exception) {
        null
    } ?: return false
    return saveBackdropBytes(context, bytes)
}

fun loadBackdrop(context: Context): Bitmap? = try {
    val file = backdropFile(context)
    if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
} catch (e: Exception) {
    null
}

fun hasBackdropPhoto(context: Context): Boolean = backdropFile(context).exists()

fun deleteBackdrop(context: Context) {
    backdropFile(context).delete()
    BackdropBus.updated.tryEmit(Unit)
}
