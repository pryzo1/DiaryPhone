package ru.absol.diaryphone

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private const val MESSAGE_PAGE_SIZE = 30
private const val MAX_ATTACHMENT_BYTES = 25 * 1024 * 1024

private val ATTACHMENT_MIME_TYPES = arrayOf(
    "application/msword",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.ms-powerpoint",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    "application/vnd.ms-excel",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "text/plain",
    "application/pdf",
    "image/*"
)

/** Имя выбранного файла из content:// URI. */
private fun pickedFileName(context: Context, uri: Uri): String {
    var name: String? = null
    try {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) name = cursor.getString(index)
            }
        }
    } catch (e: Exception) {
        // Возьмём запасное имя из URI.
    }
    return name?.takeIf { it.isNotBlank() }
        ?: uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { null }
        ?: "file"
}

// ==== Черновики писем ====

private data class StoredDraft(
    val subject: String,
    val text: String,
    val recipients: List<MessageUser>,
    val attachments: List<ElJurApi.UploadedAttachment>
)

private fun draftPrefsKey(draftKey: String): String = "message_draft_$draftKey"

private fun loadDraft(context: Context, draftKey: String): StoredDraft? {
    val raw = context.getSharedPreferences("eljur_phone", Context.MODE_PRIVATE)
        .getString(draftPrefsKey(draftKey), null) ?: return null
    return try {
        val root = JSONObject(raw)
        val recipients = mutableListOf<MessageUser>()
        val recipientsArray = root.optJSONArray("recipients") ?: JSONArray()
        for (i in 0 until recipientsArray.length()) {
            val item = recipientsArray.optJSONObject(i) ?: continue
            recipients.add(
                MessageUser(
                    id = item.optString("id"),
                    name = item.optString("name"),
                    info = item.optString("info")
                )
            )
        }
        val attachments = mutableListOf<ElJurApi.UploadedAttachment>()
        val attachmentsArray = root.optJSONArray("attachments") ?: JSONArray()
        for (i in 0 until attachmentsArray.length()) {
            val item = attachmentsArray.optJSONObject(i) ?: continue
            val id = item.optString("id")
            if (id.isNotBlank()) {
                attachments.add(ElJurApi.UploadedAttachment(id, item.optString("name")))
            }
        }
        StoredDraft(
            subject = root.optString("subject"),
            text = root.optString("text"),
            recipients = recipients,
            attachments = attachments
        )
    } catch (e: Exception) {
        null
    }
}

private fun saveDraft(
    context: Context,
    draftKey: String,
    subject: String,
    text: String,
    recipients: List<MessageUser>,
    attachments: List<ElJurApi.UploadedAttachment>
) {
    val prefs = context.getSharedPreferences("eljur_phone", Context.MODE_PRIVATE)
    if (subject.isBlank() && text.isBlank() && recipients.isEmpty() && attachments.isEmpty()) {
        prefs.edit().remove(draftPrefsKey(draftKey)).apply()
        return
    }
    try {
        val root = JSONObject()
        root.put("subject", subject)
        root.put("text", text)
        root.put("recipients", JSONArray().apply {
            recipients.forEach { user ->
                put(JSONObject().apply {
                    put("id", user.id)
                    put("name", user.name)
                    put("info", user.info)
                })
            }
        })
        root.put("attachments", JSONArray().apply {
            attachments.forEach { file ->
                put(JSONObject().apply {
                    put("id", file.id)
                    put("name", file.name)
                })
            }
        })
        prefs.edit().putString(draftPrefsKey(draftKey), root.toString()).apply()
    } catch (e: Exception) {
        // Черновик не критичен.
    }
}

private fun clearDraft(context: Context, draftKey: String) {
    context.getSharedPreferences("eljur_phone", Context.MODE_PRIVATE)
        .edit()
        .remove(draftPrefsKey(draftKey))
        .apply()
}

/**
 * Раздел «Сообщения»: входящие/исходящие, чтение письма с вложениями,
 * ответ и отправка нового письма выбранным получателям.
 */
@Composable
fun MessagesScreen(
    token: String,
    isReal: Boolean = false,
    openComposeRequest: Boolean = false,
    onComposeRequestHandled: () -> Unit = {},
    wide: Boolean = false,
    demo: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = DiaryColors.current

    var folder by rememberSaveable { mutableStateOf("inbox") }
    var messages by remember { mutableStateOf<List<MessageItem>>(emptyList()) }
    var total by remember { mutableIntStateOf(0) }
    var page by remember { mutableIntStateOf(1) }
    var loading by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadTick by remember { mutableIntStateOf(0) }

    var openedItem by remember { mutableStateOf<MessageItem?>(null) }
    var detail by remember { mutableStateOf<MessageDetail?>(null) }
    var detailLoading by remember { mutableStateOf(false) }
    var detailError by remember { mutableStateOf<String?>(null) }

    var composeOpen by remember { mutableStateOf(false) }
    var replyRecipient by remember { mutableStateOf<MessageUser?>(null) }
    var initialSubject by remember { mutableStateOf("") }
    var composeDraftKey by remember { mutableStateOf("new") }

    // На Android 8–9 для записи вложений в «Загрузки» нужно разрешение на хранилище.
    var pendingDownloads by remember { mutableStateOf<List<HwFile>>(emptyList()) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val files = pendingDownloads
        pendingDownloads = emptyList()
        if (files.isNotEmpty()) {
            if (granted) {
                files.forEach { downloadAttachment(context, it) }
            } else {
                Toast.makeText(context, "Нет доступа к папке «Загрузки»", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun startDownloads(files: List<HwFile>) {
        val valid = files.filter { it.url.isNotBlank() }
        if (valid.isEmpty()) return
        val needsPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED
        if (needsPermission) {
            pendingDownloads = valid
            permissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            valid.forEach { downloadAttachment(context, it) }
        }
    }

    fun startDownload(file: HwFile) = startDownloads(listOf(file))

    fun openMessage(item: MessageItem) {
        openedItem = item
        if (demo) {
            // В демо-режиме письмо берётся из встроенного набора, без сети.
            detail = DemoData.messageDetail(item.id)
            detailError = null
            detailLoading = false
            return
        }
        // Сначала показываем сохранённую копию, затем обновляем из сети.
        val cached = MessageCache.loadDetail(context, item.id)
        detail = cached
        detailError = null
        detailLoading = cached == null
        scope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) { ElJurApi.messageInfo(token, item.id) }
                if (loaded == null) {
                    if (cached == null) detailError = "Не удалось открыть сообщение"
                } else {
                    detail = loaded
                    detailError = null
                    withContext(Dispatchers.IO) { MessageCache.saveDetail(context, loaded) }
                }
            } catch (e: Exception) {
                if (cached == null) {
                    detailError = e.message?.ifBlank { null } ?: "Не удалось открыть сообщение"
                }
            } finally {
                detailLoading = false
            }
        }
    }

    LaunchedEffect(token, isReal, folder, reloadTick, demo) {
        openedItem = null
        detail = null
        detailError = null
        composeOpen = false
        replyRecipient = null
        initialSubject = ""
        composeDraftKey = "new"
        if (demo) {
            messages = DemoData.messages(folder)
            total = messages.size
            page = 1
            error = null
            loading = false
            return@LaunchedEffect
        }
        if (isReal && token.isNotBlank()) {
            // Мгновенно показываем кэш выбранной папки, потом обновляем.
            val cached = withContext(Dispatchers.IO) { MessageCache.loadList(context, folder) }
            messages = cached?.first.orEmpty()
            total = cached?.second ?: 0
            page = 1
            error = null
            loading = cached == null || cached.first.isEmpty()
            try {
                val result = withContext(Dispatchers.IO) {
                    ElJurApi.messages(token, folder, 1, MESSAGE_PAGE_SIZE)
                }
                messages = result.items
                total = result.total
                page = 1
                withContext(Dispatchers.IO) {
                    MessageCache.saveList(context, folder, result.items, result.total)
                }
            } catch (e: Exception) {
                if (messages.isEmpty()) {
                    total = 0
                    page = 1
                    error = e.message?.ifBlank { null } ?: "Не удалось загрузить сообщения"
                } else {
                    error = "Нет сети — показаны сохранённые письма"
                }
            } finally {
                loading = false
            }
        } else {
            messages = emptyList()
            total = 0
            page = 1
            error = null
        }
    }

    // Переход «Новое письмо» из быстрых действий (долгое нажатие на иконку).
    LaunchedEffect(openComposeRequest) {
        if (openComposeRequest) {
            replyRecipient = null
            initialSubject = ""
            composeDraftKey = "new"
            composeOpen = true
            onComposeRequestHandled()
        }
    }

    fun loadMore() {
        if (loading || loadingMore || !isReal || token.isBlank() || demo) return
        val next = page + 1
        scope.launch {
            loadingMore = true
            try {
                val result = withContext(Dispatchers.IO) {
                    ElJurApi.messages(token, folder, next, MESSAGE_PAGE_SIZE)
                }
                val existing = messages.map { it.id }.toSet()
                val combined = messages + result.items.filter { it.id !in existing }
                messages = combined
                total = result.total
                page = next
                withContext(Dispatchers.IO) {
                    MessageCache.saveList(context, folder, combined, result.total)
                }
            } catch (e: Exception) {
                error = e.message?.ifBlank { null } ?: "Не удалось загрузить сообщения"
            } finally {
                loadingMore = false
            }
        }
    }

    BackHandler(enabled = composeOpen || openedItem != null) {
        if (composeOpen) composeOpen = false else openedItem = null
    }

    if (!demo && (!isReal || token.isBlank())) {
        EmptyState(
            icon = R.drawable.ic_message,
            title = "Сообщения",
            subtitle = "Подключите аккаунт, чтобы читать и отправлять письма"
        )
        return
    }

    val listPane: @Composable () -> Unit = {
        MessagesList(
            folder = folder,
            messages = messages,
            total = total,
            loading = loading,
            loadingMore = loadingMore,
            error = error,
            onFolderChange = { folder = it },
            onRefresh = { reloadTick++ },
            onOpen = { item -> openMessage(item) },
            onLoadMore = { loadMore() },
            onCompose = {
                if (demo) {
                    Toast.makeText(
                        context,
                        "В демо-режиме письма не отправляются",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    replyRecipient = null
                    initialSubject = ""
                    composeDraftKey = "new"
                    composeOpen = true
                }
            }
        )
    }

    val readerPane: @Composable () -> Unit = {
        when {
            composeOpen -> ComposeMessageView(
                token = token,
                draftKey = composeDraftKey,
                initialRecipient = replyRecipient,
                initialSubject = initialSubject,
                onBack = { composeOpen = false },
                onSent = {
                    composeOpen = false
                    openedItem = null
                    detail = null
                    if (folder != "sent") folder = "sent" else reloadTick++
                }
            )
            openedItem != null -> MessageDetailView(
                detail = detail,
                loading = detailLoading,
                error = detailError,
                onBack = { openedItem = null },
                onRetry = { openedItem?.let { openMessage(it) } },
                onReply = { d ->
                    if (demo) {
                        Toast.makeText(
                            context,
                            "В демо-режиме письма не отправляются",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        val recipient = if (folder == "inbox") d.from else d.to.firstOrNull()
                        replyRecipient = recipient
                        composeDraftKey = "reply:${d.id}"
                        initialSubject = if (d.subject.startsWith("Re:", ignoreCase = true)) {
                            d.subject
                        } else {
                            "Re: ${d.subject}"
                        }
                        composeOpen = true
                    }
                },
                onDownload = { file -> startDownload(file) },
                onDownloadAll = { files -> startDownloads(files) }
            )
            else -> EmptyState(
                icon = R.drawable.ic_message,
                title = "Выберите письмо",
                subtitle = "Слева — входящие и исходящие письма"
            )
        }
    }

    if (wide) {
        // На широком экране список писем слева, открытое письмо — справа.
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(0.42f).fillMaxHeight()) {
                listPane()
            }
            Box(Modifier.weight(0.58f).fillMaxHeight().padding(start = 4.dp)) {
                readerPane()
            }
        }
    } else {
        when {
            composeOpen || openedItem != null -> readerPane()
            else -> listPane()
        }
    }
}

@Composable
private fun MessagesList(
    folder: String,
    messages: List<MessageItem>,
    total: Int,
    loading: Boolean,
    loadingMore: Boolean,
    error: String?,
    onFolderChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onOpen: (MessageItem) -> Unit,
    onLoadMore: () -> Unit,
    onCompose: () -> Unit
) {
    val colors = DiaryColors.current
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FolderTab(
                label = "Входящие",
                selected = folder == "inbox",
                modifier = Modifier.weight(1f)
            ) { onFolderChange("inbox") }
            FolderTab(
                label = "Исходящие",
                selected = folder == "sent",
                modifier = Modifier.weight(1f)
            ) { onFolderChange("sent") }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 16.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                if (total > 0) {
                    if (folder == "inbox") "Входящих: $total" else "Исходящих: $total"
                } else {
                    if (folder == "inbox") "Входящие письма" else "Отправленные письма"
                },
                color = colors.textMuted,
                fontSize = 11.ssp,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            SquareIconButton(R.drawable.ic_refresh, "Обновить", onRefresh)
            Spacer(Modifier.width(8.dp))
            SmallButton(
                label = "Написать",
                icon = R.drawable.ic_send,
                filled = true,
                onClick = onCompose
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when {
                loading && messages.isEmpty() -> item {
                    Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = colors.accent, strokeWidth = 2.5.dp)
                    }
                }
                error != null && messages.isEmpty() -> item {
                    EmptyState(
                        icon = R.drawable.ic_warning,
                        title = "Не удалось загрузить сообщения",
                        subtitle = error
                    )
                }
                messages.isEmpty() -> item {
                    EmptyState(
                        icon = R.drawable.ic_message,
                        title = if (folder == "inbox") "Входящих писем нет" else "Исходящих писем нет",
                        subtitle = if (folder == "inbox") {
                            "Когда вам напишут, письмо появится здесь"
                        } else {
                            "Нажмите «Написать», чтобы отправить первое письмо"
                        }
                    )
                }
                else -> {
                    if (error != null) {
                        item { ErrorBanner(message = error, onRetry = onRefresh) }
                    }
                    items(messages, key = { it.id }) { item ->
                        MessageCard(item = item, folder = folder, onClick = { onOpen(item) })
                    }
                    if (messages.size < total || loadingMore) {
                        item {
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                if (loadingMore) {
                                    CircularProgressIndicator(
                                        color = colors.accent,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(22.dp)
                                    )
                                } else {
                                    SmallButton(
                                        label = "Показать ещё",
                                        icon = R.drawable.ic_message,
                                        filled = false,
                                        onClick = onLoadMore,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    } else if (messages.isNotEmpty()) {
                        item {
                            Text(
                                "Все письма загружены",
                                color = colors.textMuted,
                                fontSize = 11.ssp,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderTab(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = DiaryColors.current
    Box(
        modifier
            .height(40.dp)
            .glassSurface(diaryShape(20), selected)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (selected) colors.onAccent else colors.textMuted,
            fontSize = 13.ssp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun MessageCard(item: MessageItem, folder: String, onClick: () -> Unit) {
    val colors = DiaryColors.current
    val unread = folder == "inbox" && item.unread
    GlassCard(onClick = onClick, contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            if (unread) {
                Box(
                    Modifier
                        .padding(top = 6.dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(colors.mint)
                )
                Spacer(Modifier.width(8.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    item.subject.ifBlank { "(без темы)" },
                    color = colors.text,
                    fontSize = 14.ssp,
                    fontWeight = if (unread) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val people = if (folder == "inbox") {
                    item.from?.name
                } else {
                    item.to.joinToString(", ") { it.name }
                }
                if (!people.isNullOrBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        if (folder == "inbox") "От: $people" else "Кому: $people",
                        color = colors.accentLight,
                        fontSize = 11.ssp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (item.preview.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        item.preview,
                        color = colors.textMuted,
                        fontSize = 12.ssp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    item.dateLabel,
                    color = colors.textMuted,
                    fontSize = 10.ssp,
                    maxLines = 1
                )
                if (item.hasFiles) {
                    Spacer(Modifier.height(6.dp))
                    Icon(
                        painter = painterResource(R.drawable.ic_download),
                        contentDescription = "Есть вложения",
                        tint = colors.accentLight,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MessageDetailView(
    detail: MessageDetail?,
    loading: Boolean,
    error: String?,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onReply: (MessageDetail) -> Unit,
    onDownload: (HwFile) -> Unit,
    onDownloadAll: (List<HwFile>) -> Unit
) {
    val colors = DiaryColors.current
    var previewFile by remember { mutableStateOf<HwFile?>(null) }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SquareIconButton(R.drawable.ic_back, "Назад", onBack)
            Spacer(Modifier.width(10.dp))
            Text(
                "Письмо",
                color = colors.text,
                fontSize = 18.ssp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            if (detail != null) {
                SmallButton(
                    label = "Ответить",
                    icon = R.drawable.ic_reply,
                    filled = true,
                    onClick = { onReply(detail) }
                )
            }
        }

        when {
            loading && detail == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.accent, strokeWidth = 2.5.dp)
            }
            error != null && detail == null -> Column(
                Modifier.fillMaxSize().padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                EmptyState(
                    icon = R.drawable.ic_warning,
                    title = "Не удалось открыть письмо",
                    subtitle = error
                )
                SmallButton(
                    label = "Повторить",
                    icon = R.drawable.ic_refresh,
                    filled = false,
                    onClick = onRetry
                )
            }
            detail != null -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    GlassCard(contentPadding = PaddingValues(16.dp)) {
                        Text(
                            detail.subject.ifBlank { "(без темы)" },
                            color = colors.text,
                            fontSize = 17.ssp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(8.dp))
                        val from = detail.from?.name?.takeIf { it.isNotBlank() }
                        if (from != null) {
                            Text(
                                "От: $from",
                                color = colors.accentLight,
                                fontSize = 12.ssp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        val to = detail.to.joinToString(", ") { it.name }.takeIf { it.isNotBlank() }
                        if (to != null) {
                            if (from != null) Spacer(Modifier.height(2.dp))
                            Text(
                                "Кому: $to",
                                color = colors.textMuted,
                                fontSize = 12.ssp
                            )
                        }
                        if (detail.dateLabel.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                detail.dateLabel,
                                color = colors.textMuted,
                                fontSize = 11.ssp
                            )
                        }
                    }
                }
                item {
                    GlassCard(contentPadding = PaddingValues(16.dp)) {
                        Text(
                            detail.text.ifBlank { "(пустое сообщение)" },
                            color = colors.text,
                            fontSize = 14.ssp,
                            lineHeight = 20.ssp
                        )
                    }
                }
                if (detail.files.isNotEmpty()) {
                    item {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(start = 4.dp, end = 4.dp, top = 10.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Вложения",
                                color = colors.text,
                                fontSize = 18.ssp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "${detail.files.size}",
                                color = colors.textMuted,
                                fontSize = 12.ssp,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(Modifier.width(8.dp))
                            SmallButton(
                                label = "Скачать все",
                                icon = R.drawable.ic_download,
                                filled = false,
                                onClick = { onDownloadAll(detail.files) }
                            )
                        }
                    }
                    items(detail.files, key = { it.url + "|" + it.name }) { file ->
                        AttachmentRow(
                            file = file,
                            onOpen = {
                                if (isPreviewableAttachment(file)) previewFile = file else onDownload(file)
                            },
                            onDownload = { onDownload(file) }
                        )
                    }
                }
            }
        }
    }

    previewFile?.let { file ->
        AttachmentPreviewDialog(
            file = file,
            onDismiss = { previewFile = null },
            onDownload = { pending -> onDownload(pending) }
        )
    }
}

@Composable
private fun AttachmentRow(
    file: HwFile,
    onOpen: () -> Unit,
    onDownload: () -> Unit
) {
    val colors = DiaryColors.current
    val image = isImageAttachment(file)
    val badge = attachmentBadgeLabel(file)
    val hint = attachmentPreviewHint(file)
    val imageState = if (image) rememberAttachmentImage(file.url) else AttachmentImageState.Failed
    Row(
        Modifier
            .fillMaxWidth()
            .clip(diaryShape(16))
            .background(colors.accent.copy(alpha = 0.10f))
            .clickable(onClick = onOpen)
            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (image) {
            Box(
                Modifier
                    .size(58.dp)
                    .clip(diaryShape(12))
                    .background(colors.accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                when (imageState) {
                    is AttachmentImageState.Ready -> Image(
                        bitmap = imageState.bitmap.asImageBitmap(),
                        contentDescription = file.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    AttachmentImageState.Loading -> CircularProgressIndicator(
                        color = colors.accentLight,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp)
                    )
                    AttachmentImageState.Failed -> Icon(
                        painter = painterResource(R.drawable.ic_photo),
                        contentDescription = "Изображение",
                        tint = colors.accentLight,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
        } else {
            Box(
                Modifier
                    .size(42.dp)
                    .clip(diaryShape(12))
                    .background(colors.accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                if (badge != null) {
                    Text(badge, color = colors.accentLight, fontSize = 10.ssp, fontWeight = FontWeight.Bold)
                } else {
                    Icon(
                        painter = painterResource(R.drawable.ic_attach),
                        contentDescription = "Вложение",
                        tint = colors.accentLight,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                file.name,
                color = colors.text,
                fontSize = 12.ssp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (hint != null) {
                Text(
                    hint,
                    color = colors.textMuted,
                    fontSize = 9.ssp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(colors.accent.copy(alpha = 0.14f))
                .clickable(onClick = onDownload),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_download),
                contentDescription = "Скачать",
                tint = colors.accentLight,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

@Composable
private fun SquareIconButton(icon: Int, description: String, onClick: () -> Unit) {
    val colors = DiaryColors.current
    Box(
        Modifier
            .size(40.dp)
            .glassSurface(diaryShape(20))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = description,
            tint = colors.accentLight,
            modifier = Modifier.size(20.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ComposeMessageView(
    token: String,
    draftKey: String,
    initialRecipient: MessageUser?,
    initialSubject: String,
    onBack: () -> Unit,
    onSent: () -> Unit
) {
    val colors = DiaryColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val savedDraft = remember(draftKey) { loadDraft(context, draftKey) }

    var recipients by remember(draftKey) {
        mutableStateOf(
            savedDraft?.recipients?.takeIf { it.isNotEmpty() } ?: if (
                initialRecipient != null && initialRecipient.id.isNotBlank()
            ) {
                listOf(initialRecipient)
            } else {
                emptyList()
            }
        )
    }
    var subject by rememberSaveable(draftKey) { mutableStateOf(savedDraft?.subject ?: initialSubject) }
    var text by rememberSaveable(draftKey) { mutableStateOf(savedDraft?.text ?: "") }
    var groups by remember { mutableStateOf<List<RecipientGroup>>(emptyList()) }
    var groupsLoading by remember { mutableStateOf(false) }
    var groupsError by remember { mutableStateOf<String?>(null) }
    var groupsLoaded by remember { mutableStateOf(false) }
    var pickerOpen by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var sendError by remember { mutableStateOf<String?>(null) }
    var attachments by remember(draftKey) {
        mutableStateOf(savedDraft?.attachments ?: emptyList())
    }
    var uploading by remember { mutableStateOf(false) }
    var uploadError by remember { mutableStateOf<String?>(null) }

    // Автоматически сохраняем черновик при любом изменении полей.
    LaunchedEffect(draftKey, subject, text, recipients, attachments) {
        saveDraft(context, draftKey, subject, text, recipients, attachments)
    }

    fun uploadPicked(uri: Uri) {
        if (uploading) return
        uploading = true
        uploadError = null
        scope.launch {
            try {
                val uploaded = withContext(Dispatchers.IO) {
                    val resolver = context.contentResolver
                    val name = pickedFileName(context, uri)
                    val mime = resolver.getType(uri) ?: "application/octet-stream"
                    val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("Не удалось открыть файл")
                    if (bytes.size > MAX_ATTACHMENT_BYTES) {
                        throw IllegalStateException("Файл больше 25 МБ")
                    }
                    ElJurApi.uploadAttachment(token, name, mime, bytes)
                }
                attachments = attachments + uploaded
            } catch (e: Exception) {
                uploadError = e.message?.ifBlank { null } ?: "Не удалось загрузить файл"
            } finally {
                uploading = false
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) uploadPicked(uri)
    }

    fun loadReceivers() {
        if (groupsLoading) return
        groupsLoading = true
        groupsError = null
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) { ElJurApi.messageReceivers(token) }
                groups = result
                groupsLoaded = true
            } catch (e: Exception) {
                groupsError = e.message?.ifBlank { null } ?: "Не удалось загрузить получателей"
            } finally {
                groupsLoading = false
            }
        }
    }

    LaunchedEffect(Unit) {
        if (!groupsLoaded && groups.isEmpty()) loadReceivers()
    }

    fun send() {
        if (sending) return
        if (uploading) {
            sendError = "Дождитесь окончания загрузки вложения"
            return
        }
        val ids = recipients.map { it.id }.filter { it.isNotBlank() }
        val validation = when {
            ids.isEmpty() -> "Выберите хотя бы одного получателя"
            subject.isBlank() -> "Укажите тему"
            text.isBlank() -> "Введите текст сообщения"
            else -> null
        }
        if (validation != null) {
            sendError = validation
            return
        }
        sending = true
        sendError = null
        scope.launch {
            try {
                val ok = withContext(Dispatchers.IO) {
                    ElJurApi.sendMessage(token, subject.trim(), text.trim(), ids, attachments)
                }
                if (ok) {
                    clearDraft(context, draftKey)
                    Toast.makeText(context, "Сообщение отправлено", Toast.LENGTH_SHORT).show()
                    onSent()
                } else {
                    sendError = "Сервер не принял сообщение"
                }
            } catch (e: Exception) {
                sendError = e.message?.ifBlank { null } ?: "Не удалось отправить сообщение"
            } finally {
                sending = false
            }
        }
    }

    if (pickerOpen) {
        BackHandler { pickerOpen = false }
        RecipientPickerView(
            groups = groups,
            loading = groupsLoading,
            error = groupsError,
            selected = recipients,
            onRetry = { loadReceivers() },
            onToggle = { user ->
                recipients = if (recipients.any { it.id == user.id }) {
                    recipients.filterNot { it.id == user.id }
                } else {
                    recipients + user
                }
            },
            onDone = { pickerOpen = false },
            onBack = { pickerOpen = false }
        )
        return
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SquareIconButton(R.drawable.ic_back, "Назад", onBack)
            Spacer(Modifier.width(10.dp))
            Text(
                "Новое письмо",
                color = colors.text,
                fontSize = 18.ssp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            if (sending || uploading) {
                CircularProgressIndicator(
                    color = colors.accent,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(22.dp)
                )
            } else {
                SmallButton(
                    label = "Отправить",
                    icon = R.drawable.ic_send,
                    filled = true,
                    onClick = { send() }
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                GlassCard(contentPadding = PaddingValues(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Кому",
                            color = colors.text,
                            fontSize = 13.ssp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        SmallButton(
                            label = if (recipients.isEmpty()) "Выбрать" else "Изменить",
                            icon = R.drawable.ic_message,
                            filled = false,
                            onClick = { pickerOpen = true }
                        )
                    }
                    if (recipients.isEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Получатели не выбраны",
                            color = colors.textMuted,
                            fontSize = 12.ssp
                        )
                    } else {
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            recipients.forEach { user ->
                                Row(
                                    Modifier
                                        .clip(diaryShape(14))
                                        .background(colors.accent.copy(alpha = 0.16f))
                                        .clickable {
                                            recipients = recipients.filterNot { it.id == user.id }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        user.name,
                                        color = colors.text,
                                        fontSize = 11.ssp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        "×",
                                        color = colors.accentLight,
                                        fontSize = 13.ssp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item {
                OutlinedTextField(
                    value = subject,
                    onValueChange = { subject = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Тема") },
                    singleLine = true,
                    shape = diaryShape(16)
                )
            }
            item {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 160.dp),
                    label = { Text("Сообщение") },
                    minLines = 6,
                    shape = diaryShape(16)
                )
            }
            item {
                GlassCard(contentPadding = PaddingValues(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Вложения",
                                color = colors.text,
                                fontSize = 13.ssp,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (attachments.isEmpty() && !uploading) {
                                Text(
                                    "Документы, PDF или изображения до 25 МБ",
                                    color = colors.textMuted,
                                    fontSize = 11.ssp
                                )
                            }
                        }
                        if (uploading) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    color = colors.accent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "Загрузка…",
                                    color = colors.textMuted,
                                    fontSize = 11.ssp
                                )
                            }
                        } else {
                            SmallButton(
                                label = "Прикрепить",
                                icon = R.drawable.ic_attach,
                                filled = false,
                                onClick = { filePicker.launch(ATTACHMENT_MIME_TYPES) }
                            )
                        }
                    }
                    if (attachments.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        attachments.forEach { file ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp)
                                    .clip(diaryShape(14))
                                    .background(colors.accent.copy(alpha = 0.10f))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_attach),
                                    contentDescription = null,
                                    tint = colors.accentLight,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    file.name,
                                    color = colors.text,
                                    fontSize = 12.ssp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "×",
                                    color = colors.accentLight,
                                    fontSize = 16.ssp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable {
                                            attachments = attachments.filterNot { it.id == file.id }
                                        }
                                        .padding(horizontal = 4.dp)
                                )
                            }
                        }
                    }
                    if (uploadError != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            uploadError!!,
                            color = colors.pink,
                            fontSize = 11.ssp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
            if (sendError != null) {
                item {
                    Text(
                        sendError!!,
                        color = colors.pink,
                        fontSize = 12.ssp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
            item {
                Text(
                    if (text.isNotBlank() || attachments.isNotEmpty()) {
                        "Черновик сохраняется автоматически — можно вернуться позже"
                    } else {
                        "Текст письма сохраняется как черновик автоматически"
                    },
                    color = colors.textMuted,
                    fontSize = 10.ssp,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecipientPickerView(
    groups: List<RecipientGroup>,
    loading: Boolean,
    error: String?,
    selected: List<MessageUser>,
    onRetry: () -> Unit,
    onToggle: (MessageUser) -> Unit,
    onDone: () -> Unit,
    onBack: () -> Unit
) {
    val colors = DiaryColors.current
    var selectedGroupKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(groups) {
        if (selectedGroupKey == null || groups.none { it.key == selectedGroupKey }) {
            selectedGroupKey = groups.firstOrNull()?.key
        }
    }
    val currentGroup = groups.firstOrNull { it.key == selectedGroupKey } ?: groups.firstOrNull()
    val selectedIds = remember(selected) { selected.map { it.id }.toSet() }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SquareIconButton(R.drawable.ic_back, "Назад", onBack)
            Spacer(Modifier.width(10.dp))
            Text(
                "Получатели",
                color = colors.text,
                fontSize = 18.ssp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            SmallButton(
                label = if (selected.isEmpty()) "Готово" else "Готово (${selected.size})",
                icon = R.drawable.ic_check,
                filled = true,
                onClick = onDone
            )
        }

        when {
            loading && groups.isEmpty() -> Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = colors.accent, strokeWidth = 2.5.dp)
            }
            error != null && groups.isEmpty() -> Column(
                Modifier.fillMaxSize().padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                EmptyState(
                    icon = R.drawable.ic_warning,
                    title = "Не удалось загрузить получателей",
                    subtitle = error
                )
                SmallButton(
                    label = "Повторить",
                    icon = R.drawable.ic_refresh,
                    filled = false,
                    onClick = onRetry
                )
            }
            groups.isEmpty() -> EmptyState(
                icon = R.drawable.ic_message,
                title = "Получателей нет",
                subtitle = "Список получателей пуст"
            )
            else -> {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(groups, key = { it.key }) { group ->
                        val active = group.key == currentGroup?.key
                        Box(
                            Modifier
                                .height(36.dp)
                                .glassSurface(diaryShape(18), active)
                                .clickable { selectedGroupKey = group.key }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                group.title,
                                color = if (active) colors.onAccent else colors.textMuted,
                                fontSize = 12.ssp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }

                val users = currentGroup?.users.orEmpty()
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 8.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(users, key = { it.id.ifBlank { it.name } }) { user ->
                        val checked = user.id in selectedIds
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .glassSurface(diaryShape(16), checked)
                                .clickable { onToggle(user) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    user.name,
                                    color = if (checked) colors.onAccent else colors.text,
                                    fontSize = 13.ssp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (user.info.isNotBlank()) {
                                    Text(
                                        user.info,
                                        color = if (checked) {
                                            colors.onAccent.copy(alpha = 0.8f)
                                        } else {
                                            colors.textMuted
                                        },
                                        fontSize = 11.ssp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (checked) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_check),
                                    contentDescription = "Выбран",
                                    tint = colors.onAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
