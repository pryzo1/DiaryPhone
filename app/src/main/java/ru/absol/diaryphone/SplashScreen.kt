package ru.absol.diaryphone

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Анимированная заставка при холодном старте: логотип плавно появляется,
 * вокруг расходятся цветные круги, затем весь экран растворяется в приложении.
 * Иконка и палитра подстраиваются под выбранную иконку приложения.
 */
@Composable
fun AnimatedSplash(iconId: String = "default") {
    var visible by rememberSaveable { mutableStateOf(true) }
    if (!visible) return

    val style = remember(iconId) { splashStyle(iconId) }
    val iconRes = remember(iconId) { AppIcons.res(iconId) }

    val logoScale = remember { Animatable(0.55f) }
    val logoAlpha = remember { Animatable(0f) }
    val logoRotation = remember { Animatable(-14f) }
    val titleAlpha = remember { Animatable(0f) }
    val titleShift = remember { Animatable(18f) }
    val ringPhase = remember { Animatable(0f) }
    val overlayAlpha = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        launch {
            logoScale.animateTo(1.06f, tween(520, easing = FastOutSlowInEasing))
            logoScale.animateTo(1f, tween(220, easing = FastOutSlowInEasing))
        }
        launch {
            logoAlpha.animateTo(1f, tween(360, easing = FastOutSlowInEasing))
        }
        launch {
            logoRotation.animateTo(0f, tween(760, easing = FastOutSlowInEasing))
        }
        launch {
            ringPhase.animateTo(1f, tween(1300, easing = LinearEasing))
        }
        launch {
            delay(260)
            titleAlpha.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
        }
        launch {
            delay(260)
            titleShift.animateTo(0f, tween(460, easing = FastOutSlowInEasing))
        }
        delay(1500)
        overlayAlpha.animateTo(0f, tween(300, easing = FastOutSlowInEasing))
        visible = false
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(1)),
        exit = fadeOut(tween(280))
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(style.background)
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { visible = false },
            contentAlignment = Alignment.Center
        ) {
            val phase = ringPhase.value
            Canvas(Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val base = size.minDimension * 0.26f
                val purple = style.glow
                val pink = style.secondary
                // Мягкое цветное свечение под логотипом.
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            purple.copy(alpha = 0.42f * logoAlpha.value),
                            Color.Transparent
                        ),
                        center = center,
                        radius = base * 2.6f
                    ),
                    radius = base * 2.6f,
                    center = center
                )
                // Две расходящиеся волны-кольца.
                repeat(2) { index ->
                    val wave = (phase - index * 0.22f).coerceIn(0f, 1f)
                    if (wave > 0f && wave < 1f) {
                        val eased = FastOutSlowInEasing.transform(wave)
                        drawCircle(
                            color = (if (index == 0) purple else pink).copy(
                                alpha = (1f - eased) * 0.45f
                            ),
                            radius = base * (1f + eased * 1.9f),
                            center = center,
                            style = androidx.compose.ui.graphics.drawscope.Stroke(
                                width = 3.dp.toPx() * (1f - eased * 0.5f)
                            )
                        )
                    }
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.alpha(overlayAlpha.value)
            ) {
                Image(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    modifier = Modifier
                        .size(112.dp)
                        .scale(logoScale.value)
                        .rotate(logoRotation.value)
                        .alpha(logoAlpha.value)
                )
                Spacer(Modifier.height(18.dp))
                Text(
                    "Дневник",
                    color = Color(0xFFF5F2FF),
                    fontSize = 26.ssp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .alpha(titleAlpha.value)
                        .scale(0.92f + titleAlpha.value * 0.08f, 0.92f + titleAlpha.value * 0.08f)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "ЭлЖур в телефоне",
                    color = style.subtitle,
                    fontSize = 13.ssp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .alpha(titleAlpha.value * 0.9f)
                        .scale(0.94f + titleAlpha.value * 0.06f, 0.94f + titleAlpha.value * 0.06f)
                )
            }
        }
    }
}

/** Палитра заставки под выбранную иконку приложения. */
private data class SplashStyle(
    val background: List<Color>,
    val glow: Color,
    val secondary: Color,
    val subtitle: Color
)

private fun splashStyle(iconId: String): SplashStyle {
    // Своя иконка из генератора: заставка в цветах выбранного фона.
    AppIcons.customBackground(iconId)?.let { bg ->
        return SplashStyle(
            bg.splash.map { Color(it) },
            Color(bg.glow),
            Color(bg.secondary),
            Color(bg.subtitle)
        )
    }
    return legacySplashStyle(iconId)
}

private fun legacySplashStyle(iconId: String): SplashStyle = when (iconId) {
    "mint" -> SplashStyle(
        listOf(Color(0xFF071714), Color(0xFF0F2622), Color(0xFF163830)),
        Color(0xFF39D2B4),
        Color(0xFFFFD166),
        Color(0xFF9FE3D3)
    )
    "sunset" -> SplashStyle(
        listOf(Color(0xFF170911), Color(0xFF2C1420), Color(0xFF3D1C2B)),
        Color(0xFFFF8A5C),
        Color(0xFF4ED9C0),
        Color(0xFFFFC2A8)
    )
    "night" -> SplashStyle(
        listOf(Color(0xFF07070A), Color(0xFF0F0F15), Color(0xFF191922)),
        Color(0xFF9A9AB0),
        Color(0xFF6C6C85),
        Color(0xFFC3C3D4)
    )
    "ocean" -> SplashStyle(
        listOf(Color(0xFF05101F), Color(0xFF0A1E3A), Color(0xFF11305A)),
        Color(0xFF3B9BFF),
        Color(0xFF4EE0C8),
        Color(0xFF9CCBFF)
    )
    "forest" -> SplashStyle(
        listOf(Color(0xFF07130C), Color(0xFF0E2416), Color(0xFF163823)),
        Color(0xFF57C97A),
        Color(0xFFFFD166),
        Color(0xFFA8E6B8)
    )
    "berry" -> SplashStyle(
        listOf(Color(0xFF1E0713), Color(0xFF3A1025), Color(0xFF4D1632)),
        Color(0xFFF062A8),
        Color(0xFFFFD36E),
        Color(0xFFFFB3D6)
    )
    "gold" -> SplashStyle(
        listOf(Color(0xFF161005), Color(0xFF2B210A), Color(0xFF3C2E0F)),
        Color(0xFFD9A441),
        Color(0xFFFF6B9D),
        Color(0xFFF0D9A0)
    )
    "red" -> SplashStyle(
        listOf(Color(0xFF1C0509), Color(0xFF38101A), Color(0xFF4A1521)),
        Color(0xFFFF4D64),
        Color(0xFFFFC857),
        Color(0xFFFFB4BE)
    )
    "blue" -> SplashStyle(
        listOf(Color(0xFF041024), Color(0xFF0A2148), Color(0xFF0F3068)),
        Color(0xFF3B82F6),
        Color(0xFF38BDF8),
        Color(0xFFA9CDFF)
    )
    else -> SplashStyle(
        listOf(Color(0xFF0D0A1E), Color(0xFF1B1438), Color(0xFF241A4A)),
        Color(0xFF7C5CFF),
        Color(0xFFFF6B9D),
        Color(0xFFB9AEE6)
    )
}
