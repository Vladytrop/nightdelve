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
                // Земля и мягкие тени под фигурами.
                drawLine(Palette.border, Offset(0f, groundY), Offset(w, groundY), 2f)
                drawOval(
                    Palette.background.copy(alpha = 0.6f),
                    topLeft = Offset(heroBase.x - 38f * scale, groundY - 6f * scale),
                    size = Size(76f * scale, 12f * scale),
                )
                drawOval(
                    Palette.background.copy(alpha = 0.6f),
                    topLeft = Offset(enemyBase.x - 52f * scale, groundY - 6f * scale),
                    size = Size(104f * scale, 12f * scale),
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

                // Свечение стихии: мягкий ореол, а не плоский диск.
                drawGlow(
                    center = Offset(heroBase.x + heroLunge, heroBase.y - 52f * scale),
                    radius = 128f * scale,
                    color = elementColor(heroElement),
                )
                drawGlow(
                    center = Offset(enemyBase.x + enemyLunge, enemyBase.y - 40f * scale),
                    radius = 128f * scale,
                    color = elementColor(enemyElement),
                )

                drawDelver(
                    base = Offset(heroBase.x + heroLunge, heroBase.y + breathe + heroSink),
                    scale = scale,
                    color = elementColor(heroElement),
                    alpha = if (heroDead) 0.32f else 1f,
                    flash = heroFlash,
                )
                drawMonster(
                    id = enemyId,
                    base = Offset(enemyBase.x + enemyLunge, enemyBase.y + breathe * 0.8f + enemySink),
                    scale = scale,
                    color = elementColor(enemyElement),
                    alpha = if (enemyDead) 0.32f else 1f,
                    flash = enemyFlash,
                    clock = clock,
                )

                drawStatuses(
                    Offset(heroBase.x + heroLunge, heroBase.y + breathe + heroSink),
                    scale, heroStatuses, clock,
                )
                drawStatuses(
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

private fun DrawScope.drawDelver(
    base: Offset,
    scale: Float,
    color: Color,
    alpha: Float,
    flash: Float,
) {
    val tint = Color.White.copy(alpha = flash * 0.6f)

    val hipY = base.y - 50f * scale
    val shoulderY = base.y - 88f * scale
    val headC = Offset(base.x + 1f * scale, base.y - 103f * scale)
    val headR = 12f * scale

    // Ноги: бедро, голень, ступня. Дальняя нога темнее — объём без градиента.
    fun leg(side: Float, shade: Float) {
        val hip = Offset(base.x + side * 8f * scale, hipY)
        val knee = Offset(base.x + side * 13f * scale, base.y - 26f * scale)
        val foot = Offset(base.x + side * 16f * scale, base.y - 3f * scale)
        drawLine(color.copy(alpha = alpha * shade), hip, knee, 7f * scale, StrokeCap.Round)
        drawLine(color.copy(alpha = alpha * shade), knee, foot, 6f * scale, StrokeCap.Round)
        drawRoundRect(
            Palette.background.copy(alpha = alpha * 0.7f),
            topLeft = Offset(foot.x - (if (side < 0f) 8f else 3f) * scale, base.y - 5f * scale),
            size = Size(11f * scale, 5f * scale),
            cornerRadius = CornerRadius(2.5f * scale),
        )
    }
    leg(-1f, 0.45f)
    leg(1f, 0.8f)

    // Плащ: от плеч к рваному подолу, короче бёдер — ноги видны.
    val cloak = Path().apply {
        moveTo(base.x - 16f * scale, shoulderY)
        quadraticTo(base.x - 21f * scale, base.y - 62f * scale, base.x - 27f * scale, base.y - 44f * scale)
        lineTo(base.x - 14f * scale, base.y - 38f * scale)
        lineTo(base.x - 2f * scale, base.y - 46f * scale)
        lineTo(base.x + 12f * scale, base.y - 37f * scale)
        lineTo(base.x + 26f * scale, base.y - 45f * scale)
        quadraticTo(base.x + 20f * scale, base.y - 64f * scale, base.x + 16f * scale, shoulderY)
        close()
    }
    drawPath(cloak, color.copy(alpha = alpha))

    // Подкладка и тень подола.
    val lining = Path().apply {
        moveTo(base.x - 12f * scale, base.y - 58f * scale)
        lineTo(base.x - 23f * scale, base.y - 43f * scale)
        lineTo(base.x - 8f * scale, base.y - 40f * scale)
        lineTo(base.x + 2f * scale, base.y - 45f * scale)
        lineTo(base.x + 10f * scale, base.y - 42f * scale)
        close()
    }
    drawPath(lining, Palette.background.copy(alpha = alpha * 0.22f))

    // Свет по левому краю плаща.
    drawLine(
        Palette.text.copy(alpha = alpha * 0.16f),
        Offset(base.x - 15f * scale, shoulderY + 6f * scale),
        Offset(base.x - 24f * scale, base.y - 46f * scale),
        strokeWidth = 2.5f * scale,
        cap = StrokeCap.Round,
    )

    // Пояс — тонкая перевязь, не полоса поперёк.
    drawLine(
        Palette.background.copy(alpha = alpha * 0.45f),
        Offset(base.x - 15f * scale, base.y - 68f * scale),
        Offset(base.x + 18f * scale, base.y - 55f * scale),
        strokeWidth = 3f * scale,
        cap = StrokeCap.Round,
    )

    // Рука: плечо, локоть, кисть.
    val shoulder = Offset(base.x + 12f * scale, shoulderY + 5f * scale)
    val elbow = Offset(base.x + 21f * scale, base.y - 74f * scale)
    val hand = Offset(base.x + 27f * scale, base.y - 84f * scale)
    drawLine(color.copy(alpha = alpha * 0.95f), shoulder, elbow, 6f * scale, StrokeCap.Round)
    drawLine(color.copy(alpha = alpha * 0.95f), elbow, hand, 5f * scale, StrokeCap.Round)

    // Клинок: полотно, гарда, рукоять.
    drawLine(
        Palette.gold.copy(alpha = alpha),
        Offset(hand.x + 2f * scale, hand.y - 4f * scale),
        Offset(hand.x + 10f * scale, hand.y - 54f * scale),
        strokeWidth = 3.5f * scale,
        cap = StrokeCap.Round,
    )
    drawLine(
        Palette.gold.copy(alpha = alpha * 0.85f),
        Offset(hand.x - 4f * scale, hand.y - 5f * scale),
        Offset(hand.x + 8f * scale, hand.y - 2f * scale),
        strokeWidth = 3f * scale,
        cap = StrokeCap.Round,
    )
    drawLine(
        Palette.background.copy(alpha = alpha * 0.8f),
        hand,
        Offset(hand.x - 4f * scale, hand.y + 7f * scale),
        strokeWidth = 3f * scale,
        cap = StrokeCap.Round,
    )

    // Капюшон: остроконечный, с напуском на плечи.
    val hood = Path().apply {
        moveTo(base.x - headR * 1.05f, headC.y + headR * 0.55f)
        quadraticTo(base.x - headR * 1.15f, headC.y - headR * 0.75f, base.x - headR * 0.15f, headC.y - headR * 1.32f)
        lineTo(base.x + headR * 0.75f, headC.y - headR * 1.1f)
        quadraticTo(base.x + headR * 1.1f, headC.y - headR * 0.2f, base.x + headR * 0.95f, headC.y + headR * 0.6f)
        lineTo(base.x + headR * 0.2f, headC.y + headR * 0.95f)
        close()
    }
    drawPath(hood, color.copy(alpha = alpha))
    // Напуск капюшона на плечи.
    drawArc(
        color.copy(alpha = alpha * 0.85f),
        startAngle = 190f,
        sweepAngle = 160f,
        useCenter = true,
        topLeft = Offset(base.x - headR * 1.25f, headC.y + headR * 0.15f),
        size = Size(headR * 2.5f, headR * 1.5f),
    )

    // Тень внутри капюшона: сужается книзу, как настоящий проём.
    val faceOpening = Path().apply {
        moveTo(headC.x - headR * 0.46f, headC.y - headR * 0.3f)
        quadraticTo(headC.x - headR * 0.5f, headC.y + headR * 0.42f, headC.x - headR * 0.1f, headC.y + headR * 0.5f)
        quadraticTo(headC.x + headR * 0.42f, headC.y + headR * 0.32f, headC.x + headR * 0.46f, headC.y - headR * 0.36f)
        quadraticTo(headC.x, headC.y - headR * 0.56f, headC.x - headR * 0.46f, headC.y - headR * 0.3f)
        close()
    }
    drawPath(faceOpening, Palette.background.copy(alpha = alpha * 0.95f))
    // Взгляд в сторону врага — тонкая щель под наклоном.
    drawLine(
        Palette.gold.copy(alpha = alpha * 0.9f),
        Offset(headC.x + headR * 0.02f, headC.y + headR * 0.06f),
        Offset(headC.x + headR * 0.42f, headC.y - headR * 0.02f),
        strokeWidth = 1.7f * scale,
        cap = StrokeCap.Round,
    )

    if (flash > 0f) {
        drawPath(cloak, tint)
        drawPath(hood, tint)
    }
}

private fun DrawScope.drawMonster(
    id: String,
    base: Offset,
    scale: Float,
    color: Color,
    alpha: Float,
    flash: Float,
    clock: Long,
) {
    val tint = Color.White.copy(alpha = flash * 0.55f)
    when (id) {
        "ash-crawler" -> drawCrawler(base, scale, color, alpha, tint)
        "frost-warden" -> drawWarden(base, scale, color, alpha, tint)
        "gale-wisp" -> drawWisp(base, scale, color, alpha, tint, clock)
        else -> drawCrawler(base, scale, color, alpha, tint)
    }
}

/** Ползун: панцирь с сегментами, голова с жвалами, лапы с коленями. */
private fun DrawScope.drawCrawler(base: Offset, scale: Float, color: Color, alpha: Float, tint: Color) {
    val rx = 46f * scale
    val ry = 20f * scale
    val shell = Offset(base.x + 6f * scale, base.y - 36f * scale)

    // Лапы: три с каждой стороны, бедро и голень.
    for (i in 0..2) {
        val spread = (12f + 13f * i) * scale
        val bend = (9f + 4f * i) * scale
        for (side in listOf(-1f, 1f)) {
            val attach = Offset(base.x + side * spread * 0.55f, base.y - 32f * scale)
            val knee = Offset(base.x + side * (spread + bend), base.y - 17f * scale)
            val foot = Offset(base.x + side * (spread + bend * 0.35f), base.y - 1f * scale)
            drawLine(color.copy(alpha = alpha * 0.5f), attach, knee, 3.6f * scale, StrokeCap.Round)
            drawLine(color.copy(alpha = alpha * 0.5f), knee, foot, 2.6f * scale, StrokeCap.Round)
        }
    }

    // Панцирь.
    drawOval(
        color.copy(alpha = alpha),
        topLeft = Offset(shell.x - rx, shell.y - ry),
        size = Size(rx * 2, ry * 2),
    )
    // Сегменты: тёмные борозды по панцирю.
    for (i in 0..2) {
        val x = shell.x - rx * 0.45f + rx * 0.42f * i
        drawLine(
            Palette.background.copy(alpha = alpha * 0.32f),
            Offset(x, shell.y - ry * 0.7f),
            Offset(x - 2f * scale, shell.y + ry * 0.62f),
            strokeWidth = 2f * scale,
            cap = StrokeCap.Round,
        )
    }
    // Блик на панцире.
    drawOval(
        Color.White.copy(alpha = alpha * 0.10f),
        topLeft = Offset(shell.x - rx * 0.62f, shell.y - ry * 0.82f),
        size = Size(rx * 0.85f, ry * 0.5f),
    )

    // Голова впереди, ближе к герою.
    val head = Offset(base.x - rx * 0.98f, base.y - 28f * scale)
    drawCircle(color.copy(alpha = alpha), 11f * scale, head)
    // Жвалы.
    drawLine(
        Palette.background.copy(alpha = alpha * 0.65f),
        Offset(head.x - 5f * scale, head.y + 5f * scale),
        Offset(head.x - 13f * scale, head.y + 12f * scale),
        strokeWidth = 2.4f * scale,
        cap = StrokeCap.Round,
    )
    drawLine(
        Palette.background.copy(alpha = alpha * 0.65f),
        Offset(head.x - 1f * scale, head.y + 8f * scale),
        Offset(head.x - 8f * scale, head.y + 15f * scale),
        strokeWidth = 2.4f * scale,
        cap = StrokeCap.Round,
    )
    // Глаза.
    drawCircle(Palette.gold.copy(alpha = alpha), 3.2f * scale, Offset(head.x - 3f * scale, head.y - 3f * scale))
    drawCircle(Palette.gold.copy(alpha = alpha * 0.75f), 2.1f * scale, Offset(head.x + 4f * scale, head.y - 1f * scale))

    if (tint.alpha > 0f) {
        drawOval(tint, topLeft = Offset(shell.x - rx, shell.y - ry), size = Size(rx * 2, ry * 2))
        drawCircle(tint, 11f * scale, head)
    }
}

/** Страж: сегментная броня, шлем с прорезью, щит с ободом. */
private fun DrawScope.drawWarden(base: Offset, scale: Float, color: Color, alpha: Float, tint: Color) {
    val hipY = base.y - 48f * scale
    val chestTop = base.y - 96f * scale
    val bodyW = 46f * scale
    val dark = Palette.background

    // Ноги: толстые, с наколенниками.
    drawLine(
        color.copy(alpha = alpha * 0.5f),
        Offset(base.x - 15f * scale, hipY),
        Offset(base.x - 21f * scale, base.y - 2f * scale),
        strokeWidth = 11f * scale,
        cap = StrokeCap.Round,
    )
    drawLine(
        color.copy(alpha = alpha * 0.78f),
        Offset(base.x + 15f * scale, hipY),
        Offset(base.x + 21f * scale, base.y - 2f * scale),
        strokeWidth = 11f * scale,
        cap = StrokeCap.Round,
    )
    // Ступни.
    drawRoundRect(
        dark.copy(alpha = alpha * 0.65f),
        topLeft = Offset(base.x - 30f * scale, base.y - 7f * scale),
        size = Size(20f * scale, 7f * scale),
        cornerRadius = CornerRadius(3f * scale),
    )
    drawRoundRect(
        dark.copy(alpha = alpha * 0.65f),
        topLeft = Offset(base.x + 11f * scale, base.y - 7f * scale),
        size = Size(20f * scale, 7f * scale),
        cornerRadius = CornerRadius(3f * scale),
    )

    // Корпус: две пластины с тёмным швом между ними.
    drawRoundRect(
        color.copy(alpha = alpha),
        topLeft = Offset(base.x - bodyW / 2, chestTop),
        size = Size(bodyW, hipY - chestTop + 6f * scale),
        cornerRadius = CornerRadius(11f * scale),
    )
    drawLine(
        dark.copy(alpha = alpha * 0.45f),
        Offset(base.x - bodyW / 2 + 4f * scale, chestTop + 22f * scale),
        Offset(base.x + bodyW / 2 - 4f * scale, chestTop + 22f * scale),
        strokeWidth = 2.5f * scale,
    )
    // Свет по левому краю корпуса.
    drawLine(
        Palette.text.copy(alpha = alpha * 0.16f),
        Offset(base.x - bodyW / 2 + 4f * scale, chestTop + 5f * scale),
        Offset(base.x - bodyW / 2 + 4f * scale, hipY),
        strokeWidth = 3f * scale,
        cap = StrokeCap.Round,
    )

    // Наплечники — два полукруга поверх корпуса.
    drawArc(
        color.copy(alpha = alpha * 0.9f),
        startAngle = 180f,
        sweepAngle = 180f,
        useCenter = true,
        topLeft = Offset(base.x - bodyW * 0.72f, chestTop - 6f * scale),
        size = Size(22f * scale, 20f * scale),
    )
    drawArc(
        color.copy(alpha = alpha * 0.75f),
        startAngle = 180f,
        sweepAngle = 180f,
        useCenter = true,
        topLeft = Offset(base.x + bodyW * 0.24f, chestTop - 6f * scale),
        size = Size(22f * scale, 20f * scale),
    )

    // Шлем: трапеция с гребнем и светящейся прорезью.
    val helmTop = chestTop - 26f * scale
    val helm = Path().apply {
        moveTo(base.x - 12f * scale, chestTop + 2f * scale)
        lineTo(base.x - 10f * scale, helmTop + 6f * scale)
        lineTo(base.x, helmTop)
        lineTo(base.x + 10f * scale, helmTop + 6f * scale)
        lineTo(base.x + 12f * scale, chestTop + 2f * scale)
        close()
    }
    drawPath(helm, color.copy(alpha = alpha))
    // Гребень.
    drawLine(
        dark.copy(alpha = alpha * 0.7f),
        Offset(base.x, helmTop),
        Offset(base.x, helmTop - 7f * scale),
        strokeWidth = 4f * scale,
        cap = StrokeCap.Round,
    )
    // Прорезь смотрит на героя — влево.
    drawRoundRect(
        dark.copy(alpha = alpha * 0.85f),
        topLeft = Offset(base.x - 10f * scale, helmTop + 12f * scale),
        size = Size(15f * scale, 4.5f * scale),
        cornerRadius = CornerRadius(2f * scale),
    )
    drawCircle(
        Palette.gold.copy(alpha = alpha * 0.85f),
        2.2f * scale,
        Offset(base.x - 6f * scale, helmTop + 14f * scale),
    )

    // Щит: овал с ободом и умбоном, выставлен в сторону героя.
    val shieldCx = base.x - bodyW * 0.78f
    val shieldCy = chestTop + 30f * scale
    drawOval(
        color.copy(alpha = alpha * 0.95f),
        topLeft = Offset(shieldCx - 17f * scale, shieldCy - 26f * scale),
        size = Size(34f * scale, 52f * scale),
    )
    drawOval(
        dark.copy(alpha = alpha * 0.55f),
        topLeft = Offset(shieldCx - 17f * scale, shieldCy - 26f * scale),
        size = Size(34f * scale, 52f * scale),
        style = Stroke(width = 3f * scale),
    )
    drawCircle(
        Palette.gold.copy(alpha = alpha * 0.8f),
        5f * scale,
        Offset(shieldCx, shieldCy),
    )

    // Копьё за спиной.
    drawLine(
        dark.copy(alpha = alpha * 0.55f),
        Offset(base.x + 26f * scale, base.y + 2f * scale),
        Offset(base.x + 34f * scale, chestTop - 38f * scale),
        strokeWidth = 3.5f * scale,
        cap = StrokeCap.Round,
    )

    if (tint.alpha > 0f) {
        drawRoundRect(
            tint,
            topLeft = Offset(base.x - bodyW / 2, chestTop),
            size = Size(bodyW, hipY - chestTop + 6f * scale),
            cornerRadius = CornerRadius(11f * scale),
        )
        drawPath(helm, tint)
    }
}

/** Вихрь: слоистое ядро, орбиты витков, рваный хвост. */
private fun DrawScope.drawWisp(
    base: Offset,
    scale: Float,
    color: Color,
    alpha: Float,
    tint: Color,
    clock: Long,
) {
    val center = Offset(base.x, base.y - 74f * scale)
    val core = 24f * scale

    // Хвост: несколько струй разной длины, а не один треугольник.
    for (i in -1..1) {
        val lean = i * 7f * scale
        val tail = Path().apply {
            moveTo(center.x + lean - 6f * scale, center.y + core * 0.5f)
            lineTo(center.x + lean * 1.6f - 3f * scale, base.y - 4f * scale)
            lineTo(center.x + lean * 1.6f + 8f * scale, base.y - 12f * scale)
            lineTo(center.x + lean + 6f * scale, center.y + core * 0.6f)
            close()
        }
        drawPath(tail, color.copy(alpha = alpha * (0.14f - 0.03f * kotlin.math.abs(i))))
    }

    // Ядро: три слоя, ярче к центру.
    drawCircle(color.copy(alpha = alpha * 0.35f), core * 1.25f, center)
    drawCircle(color.copy(alpha = alpha * 0.75f), core, center)
    drawCircle(
        Palette.text.copy(alpha = alpha * 0.55f),
        core * 0.45f,
        center,
    )
    // Зрачок смотрит на героя.
    drawCircle(Palette.background.copy(alpha = alpha * 0.8f), core * 0.18f, Offset(center.x - core * 0.28f, center.y))

    // Орбиты: две эллиптические дуги, вращаются в разные стороны.
    for (ring in 0..1) {
        val dir = if (ring == 0) 1f else -1f
        val phase = (clock / 1000.0 * dir + ring * 1.7).toFloat()
        val rx = core * (1.7f + 0.18f * ring)
        val ry = core * (0.62f + 0.1f * ring)
        val orbit = Path()
        val steps = 26
        val span = 4.6f
        for (i in 0..steps) {
            val a = phase + span * i / steps
            val px = center.x + kotlin.math.cos(a) * rx
            val py = center.y + sin(a) * ry
            if (i == 0) orbit.moveTo(px, py) else orbit.lineTo(px, py)
        }
        drawPath(
            orbit,
            color.copy(alpha = alpha * (0.62f - 0.22f * ring)),
            style = Stroke(width = (2.6f - 0.6f * ring) * scale, cap = StrokeCap.Round),
        )
    }

    // Отлетающие искры.
    for (i in 0..2) {
        val a = clock / 640.0 + i * 2.1
        val r = core * (2.0f + 0.35f * i)
        drawCircle(
            color.copy(alpha = alpha * 0.5f),
            core * 0.16f,
            Offset(
                center.x + (sin(a) * r).toFloat(),
                center.y + (kotlin.math.cos(a) * r * 0.55f).toFloat(),
            ),
        )
    }

    if (tint.alpha > 0f) {
        drawCircle(tint, core, center)
    }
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
                color.copy(alpha = 0.20f),
                color.copy(alpha = 0.07f),
                Color.Transparent,
            ),
            center = center,
            radius = radius,
        ),
        radius = radius,
        center = center,
    )
}

/** Индикаторы статусов у ног фигуры. */
private fun DrawScope.drawStatuses(base: Offset, scale: Float, statuses: Set<StatusKind>, clock: Long) {
    if (statuses.isEmpty()) return

    if (StatusKind.SLOW in statuses) {
        drawOval(
            Palette.water.copy(alpha = 0.5f),
            topLeft = Offset(base.x - 40f * scale, base.y - 6f * scale),
            size = Size(80f * scale, 12f * scale),
            style = Stroke(width = 2f * scale),
        )
    }

    if (StatusKind.SHIELD in statuses) {
        drawArc(
            Palette.water.copy(alpha = 0.65f),
            startAngle = 300f,
            sweepAngle = 120f,
            useCenter = false,
            topLeft = Offset(base.x - 34f * scale, base.y - 96f * scale),
            size = Size(68f * scale, 80f * scale),
            style = Stroke(width = 3f * scale),
        )
    }

    if (StatusKind.BURN in statuses) {
        for (i in 0..2) {
            val phase = (clock / 420.0 + i * 0.8) % 1.0
            val y = base.y - (56f + 40f * phase).toFloat() * scale
            val x = base.x - 18f * scale + i * 18f * scale
            drawCircle(
                Palette.fire.copy(alpha = (0.75 - phase * 0.6).toFloat()),
                radius = (3.5f - phase.toFloat() * 2f) * scale,
                center = Offset(x, y),
            )
        }
    }
}
