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
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.FilterQuality
import com.game.nightdelve.ui.render.SceneState
import com.game.nightdelve.ui.render.SpriteFigure
import com.game.nightdelve.ui.render.SpriteSet
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.game.nightdelve.core.combat.Outcome
import com.game.nightdelve.core.content.StatusKind
import com.game.nightdelve.core.element.Element
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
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
 * Арена боя: фигуры рисуются спрайтами (или плоскими путями, если атласов нет).
 *
 * <p>Анимация выводится из трёх вещей: момента последнего действия (рывок),
 * списка эффектов (числа, лечение) и текущего набора статусов на каждом юните.
 * Поза не считается: спрайтовый путь берёт готовый кадр из атласа.
 */
@Composable
internal fun BattleArena(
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
    heroDeadAt: Long = 0L,
    enemyDeadAt: Long = 0L,
    speed: Int = 1,
    sprites: SpriteSet? = null,
    gl: GlArena? = null,
) {
    val frame3d = gl?.frame

    // 3D поднимается один раз и живёт до закрытия экрана: инициализация GL
    // занимает десятки миллисекунд, повторять её на каждый кадр нельзя.
    LaunchedEffect(gl) {
        gl?.start()
    }

    // Состояние сцены собирается в композиции, а не в SideEffect: чтение часов
    // и эффектов внутри эффекта не подписывает композицию на их изменение, и
    // запрос кадра уходил бы только при сторонней перерисовке.
    val sceneState = if (gl == null) {
        null
    } else {
        SceneState(
            clock = clock,
            enemyId = enemyId,
            heroRim = Palette.steel.toArgb(),
            enemyRim = elementColor(enemyElement).toArgb(),
            heroAccent = elementColor(heroElement).toArgb(),
            enemyAccent = elementColor(enemyElement).toArgb(),
            heroMass = heroMass().toArgb(),
            enemyMass = elementMass(enemyElement).toArgb(),
            heroAttackAt = if (actorId == heroId) actorAt else 0L,
            enemyAttackAt = if (actorId == enemyId) actorAt else 0L,
            heroDead = heroDead,
            enemyDead = enemyDead,
            heroFlash = flashAlpha(fx, heroId, clock),
            enemyFlash = flashAlpha(fx, enemyId, clock),
            speed = speed,
            heroDeadAt = heroDeadAt,
            enemyDeadAt = enemyDeadAt,
        )
    }

    // Запрос кадра и публикация идут каждый кадр Compose, а не только когда
    // кадр уже есть: иначе получается блокировка «нет кадра — нет запроса».
    SideEffect {
        if (gl != null && sceneState != null) {
            gl.request(sceneState)
            gl.publish()
        }
    }

    Box(
        modifier
            .clip(RoundedCornerShape(14.dp))
            // Размер снимается с самой арены, а не с картинки 3D: картинка
            // создаётся только после первого кадра, и размер от неё приходил бы
            // никогда — рендер ждал бы размера, а размер ждал бы кадра.
            .onSizeChanged { gl?.resize(it.width, it.height) }
            .background(
                Brush.verticalGradient(
                    0f to Palette.background,
                    0.55f to Palette.surface,
                    1f to Palette.background,
                ),
            ),
    ) {
        if (frame3d != null) {
            // Кадр GL растягивается на арену; оверлеи ниже остаются Compose
            // и лежат поверх, поэтому числа урона и шкалы не размываются.
            Image(
                bitmap = frame3d,
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                // Пиксельный режим: кадр меньше арены, растягивать его надо
                // без сглаживания, иначе пиксели превращаются в кашу.
                filterQuality = if (gl.pixelated) FilterQuality.None else FilterQuality.Low,
                modifier = Modifier.fillMaxSize(),
            )
        }

        Canvas(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 8.dp)) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            // 3D уже нарисовал пол, фигуры и их тени: плоские слои не дублируем,
            // иначе поверх объёма ляжет прежняя заливка.
            val threeD = frame3d != null

            val groundY = h * 0.78f
            val scale = (h / 210f).coerceIn(0.9f, 2.6f)
            // Покачивание веса: в простое фигуры едва смещаются в противофазе,
            // иначе арена выглядит паузой, а не боем.
            val sway = sin(clock / 1050.0).toFloat() * 1.8f * scale
            val heroBase = Offset(w * 0.25f + sway, groundY)
            val enemyBase = Offset(w * 0.75f - sway, groundY)

            // Тряска арены на критическом попадании: короткий затухающий толчок.
            val shake = critShake(fx, clock) * scale
            val shakeX = sin(clock / 14.0).toFloat() * shake
            val shakeY = sin(clock / 9.0).toFloat() * shake * 0.6f

            translate(shakeX, shakeY) {
                // Пол: полоса у ног светлее комнаты и гаснет к низу и к краям.
                val floorY = groundY - 6f * scale
                if (!threeD) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.28f to Palette.surfaceRaised.copy(alpha = 0.40f),
                            0.7f to Palette.surface.copy(alpha = 0.14f),
                            1f to Color.Transparent,
                            startY = floorY - 34f * scale,
                            endY = h,
                        ),
                        topLeft = Offset(0f, floorY - 34f * scale),
                        size = Size(w, h - floorY + 34f * scale),
                    )

                    // Пятно света на полу: кромка фигур читается только на нём.
                    val podiumRadius = w * 0.58f
                    val podiumCenter = Offset(w / 2f, groundY + 4f * scale)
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

                    // Туман у пола: слой между полом и фигурами.
                    drawFloorFog(w, groundY, scale)
                }

                // Пыль в воздухе — позади фигур, чтобы не лезть на кромку.
                drawAir(w, h, groundY, enemyElement, clock)

                // Тени контакта: мягкий ореол и плотное ядро, сдвинутые против света.
                val shadowShift = -LIGHT.x * 9f * scale
                if (!threeD) {
                    drawContactShadow(heroBase, 40f * scale, 10f * scale, shadowShift)
                    drawContactShadow(enemyBase, 56f * scale, 12f * scale, shadowShift)
                }

                val breathe = sin(clock / 720.0).toFloat() * 2.4f * scale

                // Рывок: движение к центру и обратно за LUNGE_SECONDS.
                val sinceAction = if (actorAt <= 0L) 10f else (clock - actorAt) / 1000f
                val progress = (sinceAction / LUNGE_SECONDS).coerceIn(0f, 1f)
                val thrust = sin(progress * PI).toFloat() * 34f * scale
                val heroLunge = if (actorId == heroId) thrust else 0f
                val enemyLunge = if (actorId == enemyId) -thrust else 0f

                val heroFlash = flashAlpha(fx, heroId, clock)
                val enemyFlash = flashAlpha(fx, enemyId, clock)

                // Спрайты: кадр берётся из атласа, поза не считается.
                val heroSprite = sprites?.figure("hero")
                val enemySprite = sprites?.figure(SpriteSet.keyOf(enemyId))
                // Пиксель общий на обе фигуры: атласы сняты одной камерой, и
                // разный масштаб дал бы на одном экране разный размер пикселя.
                val pixel = spritePixel(heroSprite ?: enemySprite, scale)

                // Погибший оседает к земле и теряет цвет. У спрайта и наклон, и
                // оседание уже в кадрах `death`: лишний сдвиг увёл бы фигуру под пол.
                val heroSink = if (heroDead && heroSprite == null) 10f * scale else 0f
                val enemySink = if (enemyDead && enemySprite == null) 12f * scale else 0f
                // Дыхание — тоже свойство плоского вида: в спрайтах оно в кадрах.
                val heroLift = if (heroSprite != null) 0f else breathe
                val enemyLift = if (enemySprite != null) 0f else breathe * 0.8f

                // Ореол стихии приглушён: главным ярким элементом должна быть кромка.
                if (!threeD) {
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
                }

                drawStatusAura(
                    Offset(heroBase.x + heroLunge, heroBase.y + heroLift + heroSink),
                    scale, heroStatuses,
                )
                drawStatusAura(
                    Offset(enemyBase.x + enemyLunge, enemyBase.y + enemyLift + enemySink),
                    scale, enemyStatuses,
                )

                if (!threeD) {
                    val heroFeet = Offset(heroBase.x + heroLunge, heroBase.y + heroLift + heroSink)
                    val enemyFeet = Offset(enemyBase.x + enemyLunge, enemyBase.y + enemyLift + enemySink)
                    // Кадр выбирается только из часов арены, момента удара и
                    // смерти: одинаковый бой даёт одинаковые кадры.
                    if (heroSprite != null) {
                        val frame = heroSprite.frame(
                            clock = clock,
                            attackAt = if (actorId == heroId) actorAt else 0L,
                            dead = heroDead,
                            deadAt = heroDeadAt,
                            speed = speed,
                        )
                        drawSprite(heroSprite, frame, heroFeet, pixel, mirror = false, flash = heroFlash)
                    } else {
                        drawFigure(
                            figure = Figures.delver,
                            base = heroFeet,
                            scale = scale,
                            rim = Palette.steel,
                            mass = heroMass(),
                            accent = elementColor(heroElement),
                            flash = heroFlash,
                            dead = heroDead,
                            clock = clock,
                        )
                    }

                    if (enemySprite != null) {
                        val frame = enemySprite.frame(
                            clock = clock,
                            attackAt = if (actorId == enemyId) actorAt else 0L,
                            dead = enemyDead,
                            deadAt = enemyDeadAt,
                            speed = speed,
                        )
                        // Враг стоит справа и смотрит влево: зеркало спрайта,
                        // отдельные кадры для левого вида не нужны.
                        drawSprite(enemySprite, frame, enemyFeet, pixel, mirror = true, flash = enemyFlash)
                    } else {
                        drawFigure(
                            figure = Figures.enemy(enemyId),
                            base = enemyFeet,
                            scale = scale,
                            rim = elementColor(enemyElement),
                            mass = elementMass(enemyElement),
                            accent = elementColor(enemyElement),
                            flash = enemyFlash,
                            dead = enemyDead,
                            clock = clock,
                        )
                    }
                }

                // Дуга замаха: след оружия по ходу рывка. Гаснет к концу, поэтому
                // не остаётся постоянной аркой над ареной. У спрайта дуга лишняя:
                // клинок нарисован в кадре, а гладкая арка поверх пикселей
                // читается чужой деталью.
                val swing = ((sinceAction - 0.02f) / (LUNGE_SECONDS * 1.15f)).coerceIn(0f, 1f)
                if (sprites == null) when (actorId) {
                    heroId -> {
                        val pivot = Offset(heroBase.x + heroLunge + 4f * scale, heroBase.y + breathe - 74f * scale)
                        drawSwing(pivot, 52f * scale, -88f, 88f, swing, Palette.steel, scale)
                        drawSwingSparks(pivot, 52f * scale, -88f, 88f, swing, Palette.steel, clock, scale)
                    }
                    enemyId -> {
                        val pivot = Offset(enemyBase.x + enemyLunge - 4f * scale, enemyBase.y + breathe * 0.8f - 74f * scale)
                        drawSwing(pivot, 66f * scale, 100f, 100f, swing, elementColor(enemyElement), scale)
                        drawSwingSparks(pivot, 66f * scale, 100f, 100f, swing, elementColor(enemyElement), clock, scale)
                    }
                }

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

            // Виньетка поверх сцены: края темнее центра, но не больше 45 %.
            drawVignette(w, h)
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

/**
 * Дуга замаха: широкий тусклый след и узкое горячее ядро. Углы в градусах от
 * трёх часов по часовой — так же, как их считает `drawArc`.
 */
private fun DrawScope.drawSwing(
    pivot: Offset,
    radius: Float,
    startDeg: Float,
    sweepDeg: Float,
    progress: Float,
    color: Color,
    scale: Float,
) {
    if (progress <= 0f || progress >= 1f) return
    val fade = sin(progress * PI).toFloat()
    val topLeft = Offset(pivot.x - radius, pivot.y - radius * 0.9f)
    val size = Size(radius * 2f, radius * 1.8f)

    // Широкий след — только намёк на движение: плотная полоса читается
    // отдельным предметом (косой), а не следом клинка.
    drawArc(
        color = color.copy(alpha = 0.11f * fade),
        startAngle = startDeg,
        sweepAngle = sweepDeg,
        useCenter = false,
        topLeft = topLeft,
        size = size,
        style = Stroke(width = 5.5f * scale, cap = StrokeCap.Butt),
    )
    drawArc(
        color = color.copy(alpha = 0.22f * fade),
        startAngle = startDeg + sweepDeg * 0.12f,
        sweepAngle = sweepDeg * 0.80f,
        useCenter = false,
        topLeft = topLeft,
        size = size,
        style = Stroke(width = 1.6f * scale, cap = StrokeCap.Round),
    )
    drawArc(
        color = lerp(color, Color.White, 0.6f).copy(alpha = 0.55f * fade),
        startAngle = startDeg + sweepDeg * 0.42f,
        sweepAngle = sweepDeg * 0.50f,
        useCenter = false,
        topLeft = topLeft,
        size = size,
        style = Stroke(width = 1.1f * scale, cap = StrokeCap.Round),
    )
}

/** Искры у ведущего края дуги: три точки, дрожащие от кадра к кадру. */
private fun DrawScope.drawSwingSparks(
    pivot: Offset,
    radius: Float,
    startDeg: Float,
    sweepDeg: Float,
    progress: Float,
    color: Color,
    clock: Long,
    scale: Float,
) {
    if (progress <= 0f || progress >= 1f) return
    val fade = sin(progress * PI).toFloat()
    val angle = Math.toRadians((startDeg + sweepDeg * 0.82f).toDouble())
    val tip = Offset(
        pivot.x + cos(angle).toFloat() * radius,
        pivot.y + sin(angle).toFloat() * radius * 0.9f,
    )
    for (i in 0 until 3) {
        val jitter = sin(clock / 90.0 + i * 2.1).toFloat()
        drawCircle(
            color = lerp(color, Color.White, 0.5f).copy(alpha = 0.55f * fade),
            radius = (1.1f + i * 0.35f) * scale,
            center = Offset(
                tip.x + jitter * 5f * scale,
                tip.y + (i - 1) * 3.4f * scale + jitter * 2f * scale,
            ),
        )
    }
}

/**
 * Тень контакта: мягкий ореол ставит фигуру на пол, плотное ядро под ступнями
 * не даёт ей «висеть». Смещение — против света.
 */
private fun DrawScope.drawContactShadow(base: Offset, rx: Float, ry: Float, shift: Float) {
    val center = Offset(base.x + shift, base.y)
    drawOval(
        brush = Brush.radialGradient(
            0f to Palette.background.copy(alpha = 0.80f),
            0.55f to Palette.background.copy(alpha = 0.42f),
            1f to Color.Transparent,
            center = center,
            radius = rx,
        ),
        topLeft = Offset(center.x - rx, center.y - ry),
        size = Size(rx * 2f, ry * 2f),
    )
    drawOval(
        brush = Brush.radialGradient(
            0f to Palette.background.copy(alpha = 0.95f),
            1f to Color.Transparent,
            center = center,
            radius = rx * 0.45f,
        ),
        topLeft = Offset(center.x - rx * 0.5f, center.y - ry * 0.55f),
        size = Size(rx, ry * 1.1f),
    )
}

/** Туман у пола: тонкая полоса, отделяющая пол от фигур. */
private fun DrawScope.drawFloorFog(w: Float, groundY: Float, scale: Float) {
    val top = groundY - 30f * scale
    val bottom = groundY + 46f * scale
    drawRect(
        brush = Brush.verticalGradient(
            0f to Color.Transparent,
            0.5f to Palette.surface.copy(alpha = 0.26f),
            1f to Color.Transparent,
            startY = top,
            endY = bottom,
        ),
        topLeft = Offset(0f, top),
        size = Size(w, bottom - top),
    )
}

/**
 * Высота фигуры на арене в прежних единицах плоского вида: от неё считается
 * целый масштаб спрайта. Плоский герой занимал около 122 единиц.
 */
private const val FIGURE_HEIGHT = 132f

/** Сколько экранных пикселей приходится на один логический пиксель спрайта. */
private fun spritePixel(figure: SpriteFigure?, scale: Float): Int {
    if (figure == null) return 1
    val desired = FIGURE_HEIGHT * scale
    return (desired / figure.standHeight).roundToInt().coerceAtLeast(1)
}

/** Белая заливка поверх спрайта: вспышка попадания не съедает палитру. */
private val FLASH_TINT by lazy { ColorFilter.tint(Color.White, BlendMode.SrcAtop) }

/**
 * Спрайт из атласа: одна ячейка, целый масштаб, подошва на линии пола.
 *
 * <p>Кадр ложится в целые экранные пиксели, а не в дробные: дробный шаг даёт
 * разный размер пикселя по фигуре, и арт «плывёт». Выборка — ближайшим соседом
 * (`FilterQuality.None`): сглаживание вернуло бы мыло, из-за которого 005 и
 * затевалась.
 */
private fun DrawScope.drawSprite(
    figure: SpriteFigure,
    frame: Int,
    base: Offset,
    pixel: Int,
    mirror: Boolean,
    flash: Float,
) {
    val srcOffset = IntOffset((frame % figure.cells) * figure.cellWidth, 0)
    val srcSize = IntSize(figure.cellWidth, figure.cellHeight)
    val dstSize = IntSize(figure.cellWidth * pixel, figure.cellHeight * pixel)
    // Ячейка ставится подошвой на пол и серединой стоячей фигуры на место —
    // не центром ячейки: лежащая фигура ячейку расширяет, и центр уехал бы.
    val dstOffset = IntOffset(
        (base.x - figure.anchor * pixel).roundToInt(),
        (base.y - (figure.foot + 1) * pixel).roundToInt(),
    )

    fun pass(alpha: Float, filter: ColorFilter?) {
        drawImage(
            image = figure.atlas,
            srcOffset = srcOffset,
            srcSize = srcSize,
            dstOffset = dstOffset,
            dstSize = dstSize,
            alpha = alpha,
            colorFilter = filter,
            filterQuality = FilterQuality.None,
        )
    }

    if (mirror) {
        // Отражение вокруг подошвы: враг смотрит влево, кадров для этого не нужно.
        scale(scaleX = -1f, scaleY = 1f, pivot = Offset(base.x, base.y)) {
            pass(1f, null)
            if (flash > 0f) pass(flash * 0.6f, FLASH_TINT)
        }
    } else {
        pass(1f, null)
        if (flash > 0f) pass(flash * 0.6f, FLASH_TINT)
    }
}

/** Виньетка: края арены темнее центра, чтобы взгляд держался на фигурах. */private fun DrawScope.drawVignette(w: Float, h: Float) {
    val radius = (if (w > h) w else h) * 0.72f
    drawRect(
        brush = Brush.radialGradient(
            0.42f to Color.Transparent,
            0.75f to Palette.background.copy(alpha = 0.22f),
            1f to Palette.background.copy(alpha = 0.45f),
            center = Offset(w / 2f, h * 0.5f),
            radius = radius,
        ),
    )
}

/**
 * Частицы воздуха: медленно плывут от `clock`, состояние не хранится. Вид
 * зависит от стихии врага — угольки вверх, снежинки вниз, пыльца по кругу.
 * Частиц мало и они тусклые: воздух даёт жизнь, но не спорит с фигурами.
 */
private fun DrawScope.drawAir(
    w: Float,
    h: Float,
    groundY: Float,
    element: Element,
    clock: Long,
) {
    val count = 20
    val color = elementColor(element)
    for (i in 0 until count) {
        val seed = i * 0.6180339f % 1f
        val drift = (clock / 1000.0 + seed * 9.0).toFloat()
        val baseX = ((seed * 7.3f) % 1f) * w
        val span = h * 0.62f
        val rise = (drift * (0.06f + seed * 0.05f)) % 1f
        val y: Float
        val x: Float
        when (element) {
            Element.FIRE -> {
                y = groundY - 20f - rise * span
                x = baseX + sin(drift * 1.7 + seed * 6.3).toFloat() * 9f
            }
            Element.WATER -> {
                y = (h * 0.10f) + rise * span
                x = baseX + sin(drift * 0.9 + seed * 5.1).toFloat() * 12f
            }
            Element.WIND -> {
                y = (h * 0.16f) + rise * span
                x = baseX + cos(drift * 1.2 + seed * 4.7).toFloat() * 16f
            }
        }
        // К концу пути частица гаснет, чтобы не появлялась из ниоткуда.
        val fade = (1f - rise) * if (element == Element.FIRE) 1f else 1f - rise * 0.4f
        val radius = (1.1f + seed * 1.4f) * (1f + rise * 0.3f)
        drawCircle(
            color.copy(alpha = (0.10f + seed * 0.14f) * fade.coerceIn(0f, 1f)),
            radius = radius,
            center = Offset(x, y),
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
