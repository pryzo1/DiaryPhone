package ru.absol.diaryphone

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * OTA-обновления через GitHub Releases.
 *
 * В последнем релизе репозитория лежат `update.json` (версия, ссылка на APK, sha256, что нового)
 * и сам APK. Приложение сравнивает versionCode с установленным, скачивает APK, проверяет
 * контрольную сумму и открывает системный установщик (он обновит приложение поверх старого,
 * данные и настройки сохранятся).
 */
object Ota {
    const val GITHUB_OWNER = "pryzo1"
    const val GITHUB_REPO = "DiaryPhone"
    const val APK_ASSET = "DnevnikPhone.apk"
    const val UPDATE_URL =
        "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/latest/download/update.json"
    const val APK_URL =
        "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/latest/download/$APK_ASSET"
    const val RELEASES_URL = "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases"

    const val KEY_AUTO_CHECK = "ota_auto_check"
    const val KEY_SKIPPED = "ota_skipped_version"
    const val KEY_NOTIFIED = "ota_notified_version"
    const val KEY_LAST_CHECK = "ota_last_check"
    /** versionCode, с которым приложение уже запускалось: по нему показываем «Что нового». */
    const val KEY_LAST_RUN = "last_run_version_code"
    /** Префикс ключа с датой релиза (ISO) для versionCode: ota_release_date_15. */
    const val KEY_RELEASE_DATE_PREFIX = "ota_release_date_"

    data class Info(
        val versionCode: Int,
        val versionName: String,
        val apkUrl: String,
        val sha256: String,
        val notes: String,
        val size: Long,
        val publishedAt: String = ""
    )

    /** ISO-дата релиза из update.json → «28 декабря 2026». */
    fun formatReleaseDate(raw: String): String {
        val value = raw.trim()
        if (value.isEmpty()) return ""
        return try {
            val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
            parser.timeZone = TimeZone.getTimeZone("UTC")
            val date = parser.parse(value) ?: return ""
            SimpleDateFormat("d MMMM yyyy", Locale("ru")).format(date)
        } catch (e: Exception) {
            ""
        }
    }

    /** Запоминает дату релиза из update.json, чтобы показывать её в настройках офлайн. */
    fun storeReleaseDate(prefs: SharedPreferences, info: Info) {
        if (info.publishedAt.isBlank() || info.versionCode <= 0) return
        prefs.edit()
            .putString(KEY_RELEASE_DATE_PREFIX + info.versionCode, info.publishedAt)
            .apply()
    }

    fun releaseDateLabel(prefs: SharedPreferences, versionCode: Int): String {
        if (versionCode <= 0) return ""
        return formatReleaseDate(prefs.getString(KEY_RELEASE_DATE_PREFIX + versionCode, "") ?: "")
    }

    /** Установленная версия: (versionCode, versionName). */
    fun currentVersion(context: Context): Pair<Int, String> {
        return try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            @Suppress("DEPRECATION")
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode.toInt()
            } else {
                info.versionCode
            }
            code to (info.versionName ?: "")
        } catch (e: Exception) {
            0 to ""
        }
    }

    fun parseInfo(raw: String): Info? {
        return try {
            val obj = JSONObject(raw)
            val code = obj.optInt("versionCode", 0)
            val name = obj.optString("versionName", "").trim()
            if (code <= 0 || name.isBlank()) return null
            val apk = obj.optString("apkUrl", "").trim().ifBlank { APK_URL }
            Info(
                versionCode = code,
                versionName = name,
                apkUrl = apk,
                sha256 = obj.optString("sha256", "").trim().lowercase(Locale.ROOT),
                notes = obj.optString("notes", "").trim(),
                size = obj.optLong("size", 0L),
                publishedAt = obj.optString("publishedAt", "").trim()
            )
        } catch (e: Exception) {
            null
        }
    }

    /** Скачивает update.json последнего релиза. null — нет сети / репозиторий недоступен. */
    fun fetchLatest(): Info? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(UPDATE_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 15_000
                useCaches = false
                setRequestProperty("Cache-Control", "no-cache")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "DiaryPhone-OTA")
            }
            if (conn.responseCode !in 200..299) return null
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            parseInfo(text)
        } catch (e: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    /** Скачивает APK в cache/ota и проверяет sha256. */
    suspend fun downloadApk(context: Context, info: Info, onProgress: (Float) -> Unit): File =
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "ota").apply { mkdirs() }
            val target = File(dir, "DnevnikPhone-${info.versionName}.apk")
            val tmp = File(dir, target.name + ".part")
            if (tmp.exists()) tmp.delete()
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(info.apkUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 15_000
                    readTimeout = 60_000
                    useCaches = false
                    setRequestProperty("User-Agent", "DiaryPhone-OTA")
                }
                val code = conn.responseCode
                if (code !in 200..299) throw IOException("Сервер вернул ошибку $code")
                val total = conn.contentLengthLong.takeIf { it > 0 } ?: info.size
                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                var lastPercent = -1
                conn.inputStream.use { input ->
                    tmp.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            downloaded += read
                            if (total > 0) {
                                val percent = ((downloaded * 100) / total).toInt().coerceIn(0, 100)
                                if (percent != lastPercent) {
                                    lastPercent = percent
                                    onProgress(percent / 100f)
                                }
                            }
                        }
                    }
                }
                if (total > 0 && downloaded < total) {
                    throw IOException("Загрузка прервалась — попробуйте ещё раз")
                }
                if (info.sha256.isNotBlank()) {
                    val actual = digest.digest().joinToString("") { "%02x".format(it) }
                    if (!actual.equals(info.sha256, ignoreCase = true)) {
                        throw IOException("Файл обновления повреждён (не совпала контрольная сумма)")
                    }
                }
                if (target.exists()) target.delete()
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
                onProgress(1f)
                // Убираем APK прошлых версий, чтобы не занимать память.
                dir.listFiles()?.forEach { file -> if (file != target) file.delete() }
                target
            } catch (e: Exception) {
                tmp.delete()
                throw e
            } finally {
                conn?.disconnect()
            }
        }

    /** Можно ли сейчас открыть системный установщик (разрешена установка из этого приложения). */
    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    fun openInstallPermission(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                context.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}")
                    )
                )
            } catch (_: Exception) {
            }
        }
    }

    /** Открывает системный установщик для скачанного APK. */
    fun installApk(context: Context, file: File): Boolean {
        return try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                clipData = ClipData.newRawUri("apk", uri)
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun formatSize(bytes: Long): String {
        if (bytes <= 0L) return ""
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) {
            String.format(Locale("ru"), "%.1f МБ", mb)
        } else {
            String.format(Locale("ru"), "%.0f КБ", bytes / 1024.0)
        }
    }
}

private enum class UpdatePhase { Idle, Downloading, Ready, NeedPermission, Error }

/**
 * Окно обновления: что нового, загрузка с прогрессом, запрос разрешения на установку
 * и запуск системного установщика.
 */
@Composable
fun UpdateDialog(
    info: Ota.Info,
    currentVersion: String,
    onDismiss: () -> Unit
) {
    val colors = DiaryColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var phase by remember { mutableStateOf(UpdatePhase.Idle) }
    var progress by remember { mutableFloatStateOf(0f) }
    var downloadedFile by remember { mutableStateOf<File?>(null) }
    var errorText by remember { mutableStateOf("") }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val file = downloadedFile
        if (phase == UpdatePhase.NeedPermission && file != null && file.exists() &&
            Ota.canInstall(context)
        ) {
            if (Ota.installApk(context, file)) phase = UpdatePhase.Ready
        }
    }

    fun startDownload() {
        if (phase == UpdatePhase.Downloading) return
        phase = UpdatePhase.Downloading
        progress = 0f
        errorText = ""
        scope.launch {
            try {
                val file = Ota.downloadApk(context, info) { value ->
                    mainHandler.post { progress = value }
                }
                downloadedFile = file
                progress = 1f
                if (Ota.canInstall(context)) {
                    phase = UpdatePhase.Ready
                    Ota.installApk(context, file)
                } else {
                    phase = UpdatePhase.NeedPermission
                }
            } catch (e: Exception) {
                errorText = e.message?.ifBlank { null } ?: "Не удалось скачать обновление"
                phase = UpdatePhase.Error
            }
        }
    }

    fun requestInstall() {
        val file = downloadedFile
        if (file == null || !file.exists()) {
            startDownload()
            return
        }
        if (Ota.canInstall(context)) {
            if (Ota.installApk(context, file)) {
                phase = UpdatePhase.Ready
            } else {
                errorText = "Не удалось открыть системный установщик"
                phase = UpdatePhase.Error
            }
        } else {
            phase = UpdatePhase.NeedPermission
            try {
                permissionLauncher.launch(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}")
                    )
                )
            } catch (_: Exception) {
                Ota.openInstallPermission(context)
            }
        }
    }

    Dialog(onDismissRequest = { if (phase != UpdatePhase.Downloading) onDismiss() }) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(diaryShape(26))
                .background(colors.surface.copy(alpha = 0.97f))
                .glassSurface(diaryShape(26))
                .padding(16.dp)
        ) {
            Text(
                "ОБНОВЛЕНИЕ",
                color = colors.accentLight,
                fontSize = 9.ssp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.5.sp
            )
            Text(
                "Доступна версия ${info.versionName}",
                color = colors.text,
                fontSize = 18.ssp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Сейчас установлена ${currentVersion.ifBlank { "—" }}",
                color = colors.textMuted,
                fontSize = 10.ssp
            )
            if (info.notes.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    info.notes,
                    color = colors.text,
                    fontSize = 12.ssp,
                    lineHeight = 17.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState())
                )
            }
            when (phase) {
                UpdatePhase.Downloading -> {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "Загрузка… ${(progress * 100).toInt()}%",
                        color = colors.accentLight,
                        fontSize = 11.ssp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(diaryShape(4)),
                        color = colors.accent,
                        trackColor = colors.accent.copy(alpha = 0.16f)
                    )
                    val sizeText = Ota.formatSize(info.size)
                    if (sizeText.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text("Размер: $sizeText", color = colors.textMuted, fontSize = 10.ssp)
                    }
                }
                UpdatePhase.Ready -> {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Файл скачан. Нажмите «Установить» и подтвердите обновление в системном окне.",
                        color = colors.textMuted,
                        fontSize = 11.ssp,
                        lineHeight = 16.sp
                    )
                }
                UpdatePhase.NeedPermission -> {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Android нужно один раз разрешить установку обновлений из «Дневника». Нажмите «Разрешить», включите переключатель и вернитесь — установка начнётся сама.",
                        color = colors.textMuted,
                        fontSize = 11.ssp,
                        lineHeight = 16.sp
                    )
                }
                UpdatePhase.Error -> {
                    Spacer(Modifier.height(12.dp))
                    Text(errorText, color = colors.pink, fontSize = 11.ssp, lineHeight = 16.sp)
                }
                UpdatePhase.Idle -> {
                    val sizeText = Ota.formatSize(info.size)
                    if (sizeText.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text("Размер: $sizeText", color = colors.textMuted, fontSize = 10.ssp)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (phase) {
                    UpdatePhase.Downloading -> TextButton(onClick = onDismiss) {
                        Text("Отмена", color = colors.textMuted, fontSize = 12.ssp)
                    }
                    UpdatePhase.Ready, UpdatePhase.NeedPermission -> TextButton(onClick = onDismiss) {
                        Text("Позже", color = colors.textMuted, fontSize = 12.ssp)
                    }
                    UpdatePhase.Error -> TextButton(onClick = onDismiss) {
                        Text("Закрыть", color = colors.textMuted, fontSize = 12.ssp)
                    }
                    UpdatePhase.Idle -> TextButton(onClick = onDismiss) {
                        Text("Позже", color = colors.textMuted, fontSize = 12.ssp)
                    }
                }
                when (phase) {
                    UpdatePhase.Idle -> TextButton(onClick = { startDownload() }) {
                        Text("Обновить", color = colors.accentLight, fontSize = 13.ssp, fontWeight = FontWeight.Bold)
                    }
                    UpdatePhase.Ready -> TextButton(onClick = { requestInstall() }) {
                        Text("Установить", color = colors.accentLight, fontSize = 13.ssp, fontWeight = FontWeight.Bold)
                    }
                    UpdatePhase.NeedPermission -> TextButton(onClick = { requestInstall() }) {
                        Text("Разрешить", color = colors.accentLight, fontSize = 13.ssp, fontWeight = FontWeight.Bold)
                    }
                    UpdatePhase.Error -> TextButton(onClick = { startDownload() }) {
                        Text("Повторить", color = colors.accentLight, fontSize = 13.ssp, fontWeight = FontWeight.Bold)
                    }
                    UpdatePhase.Downloading -> {}
                }
            }
        }
    }
}

/**
 * Окно «Что нового» после обновления приложения: показывается один раз
 * при первом запуске новой версии, текст берётся из update.json последнего релиза.
 */
@Composable
fun WhatsNewDialog(
    versionName: String,
    notes: String,
    onDismiss: () -> Unit
) {
    val colors = DiaryColors.current
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(diaryShape(26))
                .background(colors.surface.copy(alpha = 0.97f))
                .glassSurface(diaryShape(26))
                .padding(16.dp)
        ) {
            Text(
                "ЧТО НОВОГО",
                color = colors.accentLight,
                fontSize = 9.ssp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.5.sp
            )
            Text(
                "Версия $versionName",
                color = colors.text,
                fontSize = 18.ssp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))
            Text(
                if (notes.isNotBlank()) {
                    notes
                } else {
                    "Приложение обновилось до версии $versionName. Спасибо, что пользуетесь «Дневником»!"
                },
                color = colors.text,
                fontSize = 12.ssp,
                lineHeight = 18.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState())
            )
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onDismiss) {
                    Text(
                        "Отлично",
                        color = colors.accentLight,
                        fontSize = 13.ssp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
