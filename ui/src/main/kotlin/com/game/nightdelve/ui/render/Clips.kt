package com.game.nightdelve.ui.render

import org.joml.Quaternionf
import kotlin.math.sin

/**
 * Клипы движения. Поза считается функцией времени, а не хранится кадрами:
 * так удар масштабируется скоростью боя без пересчёта и не занимает памяти.
 *
 * <p>Фазы удара взяты из школьной анимации: упреждение (замах), резкий выпад,
 * короткое удержание на контакте, восстановление. Без замаха удар читается
 * телепортом, без восстановления — рывком на месте.
 */
internal object AttackTiming {
    /** Замах: медленнее остальных фаз, иначе удар «стартует» без подготовки. */
    const val WINDUP_MS = 140f
    const val STRIKE_MS = 100f
    const val CONTACT_MS = 60f
    const val RECOVER_MS = 120f
    const val TOTAL_MS = WINDUP_MS + STRIKE_MS + CONTACT_MS + RECOVER_MS

    /** Момент контакта: по нему арена делает остановку кадра. */
    const val HIT_AT_MS = WINDUP_MS + STRIKE_MS

    /**
     * Множитель длительности для скорости боя: на 4× клип сжимается вчетверо,
     * иначе удар не успевает закончиться до следующего события ленты. Порядок
     * фаз при этом не меняется — меняется только их длительность.
     */
    fun scale(speed: Int): Float = 1f / speed.coerceIn(1, 4)

    /** Длительность клипа на этой скорости: от неё считается остановка кадра. */
    fun totalMs(speed: Int): Long = (TOTAL_MS * scale(speed)).toLong()

    /** Момент контакта на этой скорости. */
    fun hitAtMs(speed: Int): Long = (HIT_AT_MS * scale(speed)).toLong()

    fun phase(clock: Long, attackAt: Long, speed: Int = 1): Float {
        if (attackAt <= 0L) return 0f
        val total = (TOTAL_MS * scale(speed)).coerceAtLeast(1f)
        return ((clock - attackAt) / total).coerceIn(0f, 1f)
    }

    /**
     * Остановка кадра на контакте: поза не двигается [HIT_STOP_MS], поэтому
     * удар «отпечатывается». Часы арены при этом идут — стоит только поза,
     * лента событий и ход боя не ждут.
     *
     * <p>Остановка одна на удар: окно задаётся от [attackAt], а не копится
     * от кадра к кадру, поэтому на 4× она не суммируется и не «залипает».
     */
    const val HIT_STOP_MS = 60L

    /** Сколько стоит остановка на этой скорости: тот же множитель, что у клипа. */
    fun hitStopMs(speed: Int): Long = (HIT_STOP_MS * scale(speed)).toLong().coerceAtLeast(1L)

    fun poseClock(clock: Long, attackAt: Long, speed: Int = 1): Long {
        if (attackAt <= 0L) return clock
        val contact = attackAt + hitAtMs(speed)
        return if (clock in contact..(contact + hitStopMs(speed))) contact else clock
    }
}

/** Плавное торможение: выпад должен долетать, а не ползти равномерно. */
private fun easeOut(t: Float): Float = 1f - (1f - t) * (1f - t)

/**
 * Поза фигуры на момент [clock].
 *
 * <p>[speed] сжимает клип удара пропорционально скорости боя: на 4× события
 * ленты идут вчетверо чаще, и клип той же длины не успевал бы закончиться.
 *
 * <p>[deadAt] — момент гибели по часам арены. Пока его нет (в начале боя или
 * когда фигура показана уже мёртвой), берётся полностью осевшая поза: смерть
 * не «оживает» при каждом перерисовывании.
 */
internal fun poseFor(
    mannequin: Mannequin,
    clock: Long,
    attackAt: Long,
    dead: Boolean,
    speed: Int = 1,
    deadAt: Long = 0L,
): Array<Quaternionf> {
    // Мёртвая фигура замирает на моменте гибели: дыхание, шаг лап и доворот
    // корпуса останавливаются, дальше работает только клип падения.
    val frozen = if (dead && deadAt > 0L) deadAt else clock
    val pose = Array(mannequin.skeleton.poseSize()) { Quaternionf() }
    val phase = AttackTiming.phase(frozen, attackAt, speed)
    val breath = sin(frozen / 720.0).toFloat()

    when (mannequin.kind) {
        FigureKind.HERO -> heroPose(pose, breath, phase, attackAt > 0L)
        FigureKind.CRAWLER -> crawlerPose(pose, frozen, breath, phase, attackAt > 0L)
        FigureKind.WARDEN -> wardenPose(pose, breath, phase, attackAt > 0L)
        FigureKind.WISP -> wispPose(pose, frozen, breath, phase, attackAt > 0L)
    }

    if (dead) deathPose(pose, clock, deadAt, speed)
    return pose
}

/** Герой: капюшон и клинок. Удар — замах правой рукой и поворот корпуса. */
private fun heroPose(pose: Array<Quaternionf>, breath: Float, phase: Float, attacking: Boolean) {
    var shoulder = 0.05f
    var elbow = 0.15f
    var torso = 0f
    var blade = -0.35f

    if (attacking) {
        when {
            // Замах: рука уходит назад, корпус разворачивается против удара.
            phase < 0.334f -> {
                val t = easeOut(phase / 0.334f)
                shoulder = lerp(0.05f, -1.75f, t)
                elbow = lerp(0.15f, -0.25f, t)
                torso = lerp(0f, -0.38f, t)
                blade = lerp(-0.35f, -0.95f, t)
            }
            // Выпад: рука проходит вперёд, корпус доворачивается.
            phase < 0.572f -> {
                val t = easeOut((phase - 0.334f) / 0.238f)
                shoulder = lerp(-1.75f, 1.30f, t)
                elbow = lerp(-0.25f, 0.10f, t)
                torso = lerp(-0.38f, 0.42f, t)
                blade = lerp(-0.95f, 0.15f, t)
            }
            // Контакт: поза держится, иначе удар «пролетает» незамеченным.
            phase < 0.714f -> {
                shoulder = 1.30f
                elbow = 0.10f
                torso = 0.42f
                blade = 0.15f
            }
            else -> {
                val t = easeOut((phase - 0.714f) / 0.286f)
                shoulder = lerp(1.30f, 0.05f, t)
                elbow = lerp(0.10f, 0.15f, t)
                torso = lerp(0.42f, 0f, t)
                blade = lerp(0.15f, -0.35f, t)
            }
        }
    }

    pose[0] = euler(x = 0f, y = 0f, z = breath * 0.006f)
    pose[1] = euler(x = 0.02f + breath * 0.012f, y = torso, z = 0f)
    pose[2] = euler(x = -0.02f - breath * 0.008f, y = -torso * 0.4f, z = 0f)
    pose[3] = euler(z = shoulder)
    pose[4] = euler(z = elbow)
    pose[5] = euler(z = -0.05f - breath * 0.02f)
    pose[6] = euler(z = 0.15f)
    pose[7] = euler(z = -0.04f)
    pose[8] = euler(z = 0.06f)
    pose[9] = euler(z = 0.04f)
    pose[10] = euler(z = -0.06f)
    pose[11] = euler(z = blade)
}

/** Ползун: низкий и злой. Удар — наскок корпусом, лапы перебирают. */
private fun crawlerPose(
    pose: Array<Quaternionf>,
    clock: Long,
    breath: Float,
    phase: Float,
    attacking: Boolean,
) {
    var lunge = 0f
    var head = 0f
    if (attacking) {
        lunge = when {
            phase < 0.334f -> -0.22f * easeOut(phase / 0.334f)
            phase < 0.572f -> lerp(-0.22f, 0.30f, easeOut((phase - 0.334f) / 0.238f))
            phase < 0.714f -> 0.30f
            else -> lerp(0.30f, 0f, easeOut((phase - 0.714f) / 0.286f))
        }
        head = lunge * 0.8f
    }

    pose[0] = euler(z = lunge * 0.5f + breath * 0.004f)
    pose[1] = euler(z = head)
    // Лапы: каждая пара в своей фазе, иначе ползун идёт строем.
    var i = 2
    var legIndex = 0
    while (i + 1 < pose.size) {
        val wave = sin(clock / 260.0 + legIndex * 1.1).toFloat()
        pose[i] = euler(z = wave * 0.16f + lunge * 0.3f)
        pose[i + 1] = euler(z = -wave * 0.22f + lunge * 0.4f)
        i += 2
        legIndex += 1
    }
}

/** Страж: копьё опускается сверху. Тяжело, с большим замахом. */
private fun wardenPose(pose: Array<Quaternionf>, breath: Float, phase: Float, attacking: Boolean) {
    var arm = -0.15f
    var torso = 0f
    if (attacking) {
        when {
            phase < 0.334f -> {
                val t = easeOut(phase / 0.334f)
                arm = lerp(-0.15f, -1.15f, t)
                torso = lerp(0f, -0.20f, t)
            }
            phase < 0.572f -> {
                val t = easeOut((phase - 0.334f) / 0.238f)
                arm = lerp(-1.15f, 0.85f, t)
                torso = lerp(-0.20f, 0.25f, t)
            }
            phase < 0.714f -> {
                arm = 0.85f
                torso = 0.25f
            }
            else -> {
                val t = easeOut((phase - 0.714f) / 0.286f)
                arm = lerp(0.85f, -0.15f, t)
                torso = lerp(0.25f, 0f, t)
            }
        }
    }
    pose[0] = euler(z = breath * 0.005f)
    pose[1] = euler(y = torso, z = breath * 0.008f)
    pose[2] = euler(y = -torso * 0.5f)
    pose[3] = euler(z = -0.10f)
    pose[4] = euler(z = arm)
    pose[5] = euler(z = 0.03f)
    pose[6] = euler(z = -0.03f)
}

/** Вихрь: вращается вокруг своей оси, удар — разворот серпа. */
private fun wispPose(
    pose: Array<Quaternionf>,
    clock: Long,
    breath: Float,
    phase: Float,
    attacking: Boolean,
) {
    val spin = (clock / 1400.0).toFloat()
    var sweep = 0f
    if (attacking) {
        sweep = when {
            phase < 0.334f -> -0.7f * easeOut(phase / 0.334f)
            phase < 0.572f -> lerp(-0.7f, 1.9f, easeOut((phase - 0.334f) / 0.238f))
            phase < 0.714f -> 1.9f
            else -> lerp(1.9f, 0f, easeOut((phase - 0.714f) / 0.286f))
        }
    }
    pose[0] = euler(y = spin, z = breath * 0.03f)
    pose[1] = euler(y = spin * 0.6f, z = sweep)
    pose[2] = euler(z = sweep * 0.5f + breath * 0.1f)
    pose[3] = euler(z = -sweep * 0.4f - breath * 0.1f)
}

/**
 * Прогресс падения от 0 до 1: им пользуются и клип позы (просадка корпуса,
 * опускание головы), и рендер (наклон всей фигуры вокруг ступней).
 *
 * <p>Наклон вокруг ступней, а не бёдер — иначе фигура поворачивается в воздухе
 * и читается как подброшенная, а не упавшая.
 *
 * <p>`deadAt == 0` означает «фигура уже мертва»: сразу конечная поза, чтобы
 * труп не дёргался на каждом кадре.
 */
internal fun deathFall(clock: Long, deadAt: Long, speed: Int): Float {
    val full = DEATH_MS * AttackTiming.scale(speed)
    val elapsed = if (deadAt > 0L) (clock - deadAt).coerceAtLeast(0L) else full.toLong()
    return easeOut((elapsed / full).coerceIn(0f, 1f))
}

/**
 * Смерть: оседание корпуса и опускание головы поверх текущей позы.
 *
 * <p>Работает поверх позы, поэтому гибель посреди выпада начинается с выпада,
 * а не прыгает в стойку. Сам наклон фигуры делает рендер: там известен рост и
 * точка опоры.
 */
private fun deathPose(pose: Array<Quaternionf>, clock: Long, deadAt: Long, speed: Int) {
    val t = deathFall(clock, deadAt, speed)

    if (pose.isNotEmpty()) pose[0] = Quaternionf(pose[0]).mul(euler(x = -0.18f * t))
    if (pose.size > 1) pose[1] = Quaternionf(pose[1]).mul(euler(x = 0.26f * t))
    if (pose.size > 2) pose[2] = Quaternionf(pose[2]).mul(euler(x = 0.55f * t))
}

/** Сколько длится падение на 1×. На 4× делится вместе с клипом удара. */
private const val DEATH_MS = 900f

private fun lerp(from: Float, to: Float, t: Float): Float = from + (to - from) * t
