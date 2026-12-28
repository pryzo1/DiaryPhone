package ru.absol.diaryphone

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

/**
 * Генератор своей иконки: выбираем фон из 8 цветов и символ из 8 значков,
 * сразу видим готовую иконку и применяем её (приложение переключает alias).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IconBuilderDialog(
    currentId: String,
    onApply: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = DiaryColors.current
    val initialBackground = remember(currentId) {
        AppIcons.customBackground(currentId)?.id ?: AppIcons.backgrounds.first().id
    }
    val initialSymbol = remember(currentId) {
        val bg = AppIcons.customBackground(currentId)
        val symbolPart = if (bg != null) currentId.removePrefix("custom_${bg.id}_") else ""
        AppIcons.symbols.firstOrNull { it.id == symbolPart }?.id ?: AppIcons.symbols.first().id
    }
    var backgroundId by remember { mutableStateOf(initialBackground) }
    var symbolId by remember { mutableStateOf(initialSymbol) }

    val background = AppIcons.backgrounds.firstOrNull { it.id == backgroundId }
        ?: AppIcons.backgrounds.first()
    val symbol = AppIcons.symbols.firstOrNull { it.id == symbolId }
        ?: AppIcons.symbols.first()
    val option = AppIcons.customOption(background, symbol)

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
                "СВОЯ ИКОНКА",
                color = colors.accentLight,
                fontSize = 9.ssp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.5.sp
            )
            Text(
                "Генератор иконок",
                color = colors.text,
                fontSize = 18.ssp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(84.dp)
                        .clip(diaryShape(22))
                        .background(colors.accent.copy(alpha = 0.10f)),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(option?.iconRes ?: R.mipmap.ic_launcher),
                        contentDescription = "Предпросмотр иконки",
                        modifier = Modifier
                            .size(68.dp)
                            .clip(diaryShape(18))
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "${background.title} · ${symbol.title}",
                        color = colors.text,
                        fontSize = 15.ssp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Выберите фон и символ — иконка на рабочем столе сменится сразу после «Применить».",
                        color = colors.textMuted,
                        fontSize = 10.ssp,
                        lineHeight = 14.sp
                    )
                }
            }
            Spacer(Modifier.height(12.dp))

            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    "Фон",
                    color = colors.textMuted,
                    fontSize = 11.ssp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    AppIcons.backgrounds.forEach { item ->
                        val selected = item.id == backgroundId
                        Box(
                            Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(Color(item.color))
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) colors.text else colors.strokeSoft,
                                    shape = CircleShape
                                )
                                .clickable { backgroundId = item.id },
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_check),
                                    contentDescription = "Выбран фон ${item.title}",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    "Символ",
                    color = colors.textMuted,
                    fontSize = 11.ssp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    AppIcons.symbols.forEach { item ->
                        val selected = item.id == symbolId
                        Box(
                            Modifier
                                .size(42.dp)
                                .glassSurface(diaryShape(13), selected)
                                .clickable { symbolId = item.id },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(item.previewIcon),
                                contentDescription = item.title,
                                tint = if (selected) colors.onAccent else colors.text,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "8 фонов × 8 символов = ${AppIcons.backgrounds.size * AppIcons.symbols.size} своих иконок, плюс 10 готовых. Заставка подстроится под цвет фона.",
                    color = colors.textMuted,
                    fontSize = 10.ssp,
                    lineHeight = 14.sp
                )
            }

            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Отмена", color = colors.textMuted, fontSize = 12.ssp)
                }
                TextButton(
                    onClick = { option?.let { onApply(it.id) } },
                    enabled = option != null
                ) {
                    Text(
                        "Применить",
                        color = colors.accentLight,
                        fontSize = 13.ssp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
