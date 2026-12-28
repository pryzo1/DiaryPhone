package ru.absol.diaryphone

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun LoginScreen(
    loading: Boolean,
    error: String?,
    accounts: List<ElJurApi.VendorAccount>,
    onOpenBrowser: () -> Unit,
    onSelectAccount: (ElJurApi.VendorAccount) -> Unit,
    onSubmitLink: (String) -> Unit,
    savedAccounts: List<SavedAccount> = emptyList(),
    onSelectSaved: (SavedAccount) -> Unit = {},
    addingAccount: Boolean = false,
    onCancelAdd: () -> Unit = {},
    onTryDemo: () -> Unit = {}
) {
    val colors = DiaryColors.current
    var showManual by remember { mutableStateOf(false) }
    var linkText by remember { mutableStateOf("") }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier
                .size(84.dp)
                .clip(diaryShape(26))
                .background(
                    androidx.compose.ui.graphics.Brush.linearGradient(
                        listOf(colors.accent, colors.accentLight)
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_school),
                contentDescription = null,
                tint = colors.onAccent,
                modifier = Modifier.size(44.dp)
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(
            "Дневник",
            color = colors.text,
            fontSize = 34.ssp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Оценки, расписание и домашние задания\nиз ЭлЖур — всегда под рукой",
            color = colors.textMuted,
            fontSize = 14.ssp,
            textAlign = TextAlign.Center,
            lineHeight = 20.sp
        )

        Spacer(Modifier.height(26.dp))

        if (addingAccount) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { if (!loading) onCancelAdd() }) {
                    Text("← Назад", color = colors.accentLight, fontSize = 13.ssp)
                }
                Spacer(Modifier.weight(1f))
                Text("Новый аккаунт", color = colors.textMuted, fontSize = 12.ssp)
            }
            Spacer(Modifier.height(6.dp))
        }

        if (savedAccounts.isNotEmpty() && !addingAccount) {
            GlassCard(contentPadding = PaddingValues(18.dp)) {
                Text(
                    "Сохранённые аккаунты",
                    color = colors.text,
                    fontSize = 18.ssp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Нажмите, чтобы открыть дневник без повторного входа через Госуслуги",
                    color = colors.textMuted,
                    fontSize = 12.ssp
                )
                Spacer(Modifier.height(12.dp))
                savedAccounts.forEach { saved ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .glassSurface(diaryShape(18))
                            .clickable { if (!loading) onSelectSaved(saved) }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(colors.accent.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_school),
                                contentDescription = null,
                                tint = colors.accentLight,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                saved.displayTitle,
                                color = colors.text,
                                fontSize = 14.ssp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (saved.subtitle.isNotBlank()) {
                                Text(
                                    saved.subtitle,
                                    color = colors.textMuted,
                                    fontSize = 11.ssp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Text("Войти", color = colors.accentLight, fontSize = 12.ssp)
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        GlassCard(contentPadding = PaddingValues(18.dp)) {
            if (accounts.isNotEmpty()) {
                Text(
                    "Выберите школу",
                    color = colors.text,
                    fontSize = 18.ssp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "В аккаунте Госуслуг найдено несколько учебных заведений",
                    color = colors.textMuted,
                    fontSize = 12.ssp
                )
                Spacer(Modifier.height(12.dp))
                accounts.forEach { account ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .glassSurface(diaryShape(18))
                            .clickable { onSelectAccount(account) }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(colors.accent.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_school),
                                contentDescription = null,
                                tint = colors.accentLight,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                account.title,
                                color = colors.text,
                                fontSize = 14.ssp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (account.credentials.login.isNotBlank()) {
                                Text(
                                    account.credentials.login,
                                    color = colors.textMuted,
                                    fontSize = 11.ssp,
                                    maxLines = 1
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = { onSelectAccount(account) }) {
                            Text("Войти", color = colors.accentLight, fontSize = 12.ssp)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            } else {
                Text(
                    if (savedAccounts.isNotEmpty()) "Добавить аккаунт" else "Вход через Госуслуги",
                    color = colors.text,
                    fontSize = 18.ssp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    if (savedAccounts.isNotEmpty()) {
                        "Войдите через Госуслуги, чтобы добавить ещё один дневник. Текущие аккаунты останутся в списке."
                    } else {
                        "Нажмите кнопку — откроется вход через Госуслуги прямо в приложении. После входа аккаунт добавится сам."
                    },
                    color = colors.textMuted,
                    fontSize = 12.ssp,
                    lineHeight = 17.sp
                )
                Spacer(Modifier.height(16.dp))

                Row(
                    Modifier
                        .fillMaxWidth()
                        .glassSurface(diaryShape(18), selected = true)
                        .clickable { if (!loading) onOpenBrowser() }
                        .padding(vertical = 15.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (loading) {
                        CircularProgressIndicator(
                            color = colors.onAccent,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.ic_school),
                            contentDescription = null,
                            tint = colors.onAccent,
                            modifier = Modifier.size(21.dp)
                        )
                        Spacer(Modifier.width(9.dp))
                    }
                    Text(
                        if (loading) "Получаем аккаунт..." else "Войти через Госуслуги",
                        color = colors.onAccent,
                        fontSize = 15.ssp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clickable { if (!loading) onOpenBrowser() }
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Открыть вход ещё раз",
                        color = colors.accentLight,
                        fontSize = 12.ssp
                    )
                }
            }

            if (loading && accounts.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        color = colors.accent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Подключаем аккаунт...", color = colors.textMuted, fontSize = 12.ssp)
                }
            }

            if (!error.isNullOrBlank()) {
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(diaryShape(14))
                        .background(colors.pink.copy(alpha = 0.12f))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_warning),
                        contentDescription = null,
                        tint = colors.pink,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        error,
                        color = colors.pink,
                        fontSize = 12.ssp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        if (!addingAccount && accounts.isEmpty()) {
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .glassSurface(diaryShape(18))
                    .clickable { if (!loading) onTryDemo() }
                    .padding(vertical = 13.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_star),
                    contentDescription = null,
                    tint = colors.accentLight,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "Посмотреть в демо-режиме",
                    color = colors.accentLight,
                    fontSize = 14.ssp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "Без входа через Госуслуги: вымышленный ученик, оценки, расписание, ДЗ и письма",
                color = colors.note,
                fontSize = 10.ssp,
                textAlign = TextAlign.Center,
                lineHeight = 14.sp
            )
        }

        Spacer(Modifier.height(16.dp))

        TextButton(onClick = { showManual = !showManual }) {
            Text(
                if (showManual) "Скрыть ручной ввод" else "Не открылось? Вставить ссылку после входа",
                color = colors.accentLight,
                fontSize = 12.ssp
            )
        }

        AnimatedVisibility(visible = showManual) {
            GlassCard(contentPadding = PaddingValues(16.dp)) {
                Text(
                    "Скопируйте адрес страницы, на которую перенаправил браузер после Госуслуг, и вставьте его сюда.",
                    color = colors.textMuted,
                    fontSize = 11.ssp
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = linkText,
                    onValueChange = { linkText = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("https://edu.gounn.ru/journal-appredirect-action/?v_token=...", fontSize = 11.sp) },
                    minLines = 2,
                    maxLines = 4,
                    singleLine = false,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    shape = diaryShape(14)
                )
                Spacer(Modifier.height(10.dp))
                TextButton(
                    onClick = {
                        onSubmitLink(linkText)
                    },
                    enabled = linkText.isNotBlank() && !loading
                ) {
                    Text("Подключить аккаунт", color = colors.accentLight, fontSize = 13.ssp)
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        Text(
            "Приложение не хранит пароль от Госуслуг.\nСохраняется только токен доступа к дневнику.",
            color = colors.note,
            fontSize = 10.ssp,
            textAlign = TextAlign.Center,
            lineHeight = 14.sp
        )
    }
}
