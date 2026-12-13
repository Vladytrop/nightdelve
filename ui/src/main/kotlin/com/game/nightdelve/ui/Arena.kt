package com.game.nightdelve.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.game.nightdelve.core.combat.Outcome
import com.game.nightdelve.core.content.StatusKind
import com.game.nightdelve.core.element.Element
import kotlin.math.PI
import kotlin.math.sin

/** Что произошло на арене и когда — по времени кадров, в миллисекундах. */
sealed interface ArenaFx {
    val at: Long
    val targetId: String
    val key: Long
}

data class HitFx(
    override val at: Long,
    override val targetId: String,
    override val key: Long,
    val amount: Int,
    val multiplier: Int,
) : ArenaFx

data class HealFx(
    override val at: Long,
    override val targetId: String,
    override val key: Long,
    val amount: Int,
) : ArenaFx

/** Длительность всплывающего числа и вспышки попадания. */
private const val FX_LIFETIME_MS = 900L
private const val FLASH_MS = 260L
private const val CRIT_SHAKE_MS = 200L
private const val LUNGE_SECONDS = 0.30f

/**
 * Арена боя: две фигуры рисуются кодом, без картинок-ассетов.
 *
 * <p>Анимация выводится из трёх вещей: момента последнего действия (рывок),
 * списка эффектов (числа, лечение) и текущего набора статусов на каждом юните.
 */
@Composable
fun BattleArena(
    modifier: Modifier = Modifier,
    heroId: String,
    heroElement: Element,
    enemyId: String,
    enemyElement: Element,
    heroStatuses: Set<StatusKind>,
    enemyStatuses: Set<StatusKind>,
    heroGauge: Float,
    enemyGauge: Float,
    fx: List<ArenaFx>,
    clock: Long,
    actorId: String?,
    actorAt: Long,
    outcome: Outcome?,
    heroDead: Boolean,
    enemyDead: Boolean,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Palette.surface),
    ) {
        Canvas(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 8.dp)) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            val groundY = h * 0.78f
            val scale = (h / 210f).coerceIn(0.9f, 2.6f)
            val heroBase = Offset(w * 0.25f, groundY)
            val enemyBase = Offset(w * 0.75f, groundY)

            // Тряска арены на критическом попадании: короткий затухающий толчок.
            val shake = critShake(fx, clock) * scale
            val shakeX = sin(clock / 14.0).toFloat() * shake
            val shakeY = sin(clock / 9.0).toFloat() * shake * 0.6f

            translate(shakeX, shakeY) {
                // Подиум: мягкое пятно света, на котором кромка фигур читается.
                val podiumRadius = w * 0.62f
                val podiumCenter = Offset(w / 2f, groundY - 40f * scale)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Palette.podium,
                            Palette.podium.copy(alpha = 0.45f),
                            Color.Transparent,
                        ),
                        center = podiumCenter,
                        radius = podiumRadius,
                    ),
                    radius = podiumRadius,
                    center = podiumCenter,
                )

                // Земля и тени: тень уходит в сторону, противоположную свету.
                drawLine(Palette.border, Offset(0f, groundY), Offset(w, groundY), 2f)
                val shadowShift = -LIGHT.x * 7f * scale
                drawOval(
                    Palette.background.copy(alpha = 0.7f),
                    topLeft = Offset(heroBase.x - 36f * scale + shadowShift, groundY - 6f * scale),
                    size = Size(72f * scale, 11f * scale),
                )
                drawOval(
                    Palette.background.copy(alpha = 0.7f),
                    topLeft = Offset(enemyBase.x - 48f * scale + shadowShift, groundY - 6f * scale),
                    size = Size(96f * scale, 11f * scale),
                )

                val breathe = sin(clock / 720.0).toFloat() * 2.4f * scale

                // Рывок: движение к центру и обратно за LUNGE_SECONDS.
                val sinceAction = if (actorAt <= 0L) 10f else (clock - actorAt) / 1000f
                val progress = (sinceAction / LUNGE_SECONDS).coerceIn(0f, 1f)
                val thrust = sin(progress * PI).toFloat() * 34f * scale
                val heroLunge = if (actorId == heroId) thrust else 0f
                val enemyLunge = if (actorId == enemyId) -thrust else 0f

                val heroFlash = flashAlpha(fx, heroId, clock)
                val enemyFlash = flashAlpha(fx, enemyId, clock)

                // Погибший оседает к земле и теряет цвет.
                val heroSink = if (heroDead) 10f * scale else 0f
                val enemySink = if (enemyDead) 12f * scale else 0f

                // Ореол стихии приглушён: главным ярким элементом должна быть кромка.
                drawGlow(
                    center = Offset(heroBase.x + heroLunge, heroBase.y - 56f * scale),
                    radius = 128f * scale,
                    color = elementColor(heroElement),
                )
                drawGlow(
                    center = Offset(enemyBase.x + enemyLunge, enemyBase.y + Figures.enemy(enemyId).glowY * scale),
                    radius = 128f * scale,
                    color = elementColor(enemyElement),
                )

                drawStatusAura(
                    Offset(heroBase.x + heroLunge, heroBase.y + breathe + heroSink),
                    scale, heroStatuses,
                )
                drawStatusAura(
                    Offset(enemyBase.x + enemyLunge, enemyBase.y + breathe * 0.8f + enemySink),
                    scale, enemyStatuses,
                )

                drawFigure(
                    figure = Figures.delver,
                    base = Offset(heroBase.x + heroLunge, heroBase.y + breathe + heroSink),
                    scale = scale,
                    element = heroElement,
                    flash = heroFlash,
                    dead = heroDead,
                    clock = clock,
                )
                drawFigure(
                    figure = Figures.enemy(enemyId),
                    base = Offset(enemyBase.x + enemyLunge, enemyBase.y + breathe * 0.8f + enemySink),
                    scale = scale,
                    element = enemyElement,
                    flash = enemyFlash,
                    dead = enemyDead,
                    clock = clock,
                )

                drawStatusSparks(
                    Offset(heroBase.x + heroLunge, heroBase.y + breathe + heroSink),
                    scale, heroStatuses, clock,
                )
                drawStatusSparks(
                    Offset(enemyBase.x + enemyLunge, enemyBase.y + breathe * 0.8f + enemySink),
                    scale, enemyStatuses, clock,
                )

                // Шкалы действий: видно, кто копит и почему быстрый бьёт чаще.
                val gaugeWidth = 78f * scale
                drawGauge(heroBase.x + heroLunge, groundY + 12f * scale, gaugeWidth, heroGauge, elementColor(heroElement), scale)
                drawGauge(enemyBase.x + enemyLunge, groundY + 12f * scale, gaugeWidth, enemyGauge, elementColor(enemyElement), scale)
            }
        }

        Row(Modifier.fillMaxSize()) {
            FxColumn(
                modifier = Modifier.weight(1f).fillMaxHeight().padding(top = 74.dp),
                fx = fx.filter { it.targetId == heroId },
                clock = clock,
            )
            FxColumn(
                modifier = Modifier.weight(1f).fillMaxHeight().padding(top = 74.dp),
                fx = fx.filter { it.targetId == enemyId },
                clock = clock,
            )
        }

        outcome?.let { result ->
            if (result.isVictory()) {
                Text(
                    "Победа",
                    color = Palette.wind.copy(alpha = 0.85f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 3.sp,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun FxColumn(modifier: Modifier, fx: List<ArenaFx>, clock: Long) {
    Column(
        modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Top,
    ) {
        fx.forEach { item ->
            FloatingFx(item, clock)
        }
    }
}

@Composable
private fun FloatingFx(item: ArenaFx, clock: Long) {
    val elapsed = (clock - item.at).coerceAtLeast(0L)
    if (elapsed > FX_LIFETIME_MS) return
    val t = (elapsed.toFloat() / FX_LIFETIME_MS).coerceIn(0f, 1f)
    val rise = 56f * t
    val alpha = (1f - t * t).coerceIn(0f, 1f)

    when (item) {
        is HitFx -> {
            val color = when {
                item.multiplier >= 130 -> Palette.gold
                item.multiplier <= 65 -> Palette.muted
                else -> Palette.text
            }
            Text(
                text = if (item.multiplier >= 130) "${item.amount}!" else "${item.amount}",
                color = color.copy(alpha = alpha),
                fontSize = if (item.multiplier >= 130) 26.sp else 20.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.offset(y = (-rise).dp),
            )
        }
        is HealFx -> Text(
            text = "+${item.amount}",
            color = Palette.wind.copy(alpha = alpha),
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.offset(y = (-rise).dp),
        )
    }
}

/** Насколько сильно фигура вспыхнула от недавнего попадания. */
private fun flashAlpha(fx: List<ArenaFx>, id: String, clock: Long): Float {
    val last = fx.filterIsInstance<HitFx>().filter { it.targetId == id }.maxByOrNull { it.at }
        ?: return 0f
    val age = clock - last.at
    if (age < 0 || age > FLASH_MS) return 0f
    return 1f - age.toFloat() / FLASH_MS
}

/** Сила тряски арены: есть только короткий след после критического попадания. */
private fun critShake(fx: List<ArenaFx>, clock: Long): Float {
    val lastCrit = fx.filterIsInstance<HitFx>()
        .filter { it.multiplier >= 130 }
        .maxByOrNull { it.at }
        ?: return 0f
    val age = clock - lastCrit.at
    if (age < 0 || age > CRIT_SHAKE_MS) return 0f
    return (1f - age.toFloat() / CRIT_SHAKE_MS) * 5f
}


/**
 * Полоса накопленного действия: десять делений, заполняются по мере накопления.
 * Деления, а не сплошная заливка, — чтобы шкалу нельзя было спутать с полосой HP.
 */
private fun DrawScope.drawGauge(
    centerX: Float,
    y: Float,
    width: Float,
    fraction: Float,
    color: Color,
    scale: Float,
) {
    val ticks = 10
    val gap = 3f * scale
    val tickW = (width - gap * (ticks - 1)) / ticks
    val h = 5f * scale
    val left = centerX - width / 2
    val lit = (fraction.coerceIn(0f, 1f) * ticks + 0.0001f).toInt()

    for (i in 0 until ticks) {
        drawRoundRect(
            if (i < lit) color.copy(alpha = 0.9f) else Palette.border.copy(alpha = 0.5f),
            topLeft = Offset(left + i * (tickW + gap), y),
            size = Size(tickW, h),
            cornerRadius = CornerRadius(h / 2),
        )
    }
}

/** Мягкий ореол стихии вокруг фигуры. */
private fun DrawScope.drawGlow(center: Offset, radius: Float, color: Color) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                color.copy(alpha = 0.09f),
                color.copy(alpha = 0.03f),
                Color.Transparent,
            ),
            center = center,
            radius = radius,
        ),
        radius = radius,
        center = center,
    )
}

/** Аура статусов позади фигуры: рисуется до неё, поэтому кромку не пересекает. */
private fun DrawScope.drawStatusAura(base: Offset, scale: Float, statuses: Set<StatusKind>) {
    if (StatusKind.SLOW in statuses) {
        drawOval(
            Palette.water.copy(alpha = 0.5f),
            topLeft = Offset(base.x - 40f * scale, base.y - 6f * scale),
            size = Size(80f * scale, 12f * scale),
            style = Stroke(width = 2f * scale),
        )
    }

    if (StatusKind.SHIELD in statuses) {
        // Кольцо шире силуэта: снаружи видно дугу, внутри его закрывает масса.
        drawOval(
            Palette.water.copy(alpha = 0.42f),
            topLeft = Offset(base.x - 46f * scale, base.y - 116f * scale),
            size = Size(92f * scale, 118f * scale),
            style = Stroke(width = 2.5f * scale),
        )
    }
}

/** Искры горения: поверх фигуры, но внутри контура, поэтому кромку не трогают. */
private fun DrawScope.drawStatusSparks(base: Offset, scale: Float, statuses: Set<StatusKind>, clock: Long) {
    if (StatusKind.BURN !in statuses) return

    for (i in 0..2) {
        val phase = (clock / 420.0 + i * 0.8) % 1.0
        val y = base.y - (56f + 40f * phase).toFloat() * scale
        val x = base.x - 16f * scale + i * 16f * scale
        drawCircle(
            Palette.fire.copy(alpha = (0.75 - phase * 0.6).toFloat()),
            radius = (3.5f - phase.toFloat() * 2f) * scale,
            center = Offset(x, y),
        )
    }
}
