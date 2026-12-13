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
     * Границы фаз в долях клипа: те же числа, что стоят в позах, но выведенные
     * из длительностей. По ним выбирается кадр спрайта и считается поза 3D —
     * кадр и поза не могут разъехаться.
     */
    const val WINDUP_PHASE = WINDUP_MS / TOTAL_MS
    const val STRIKE_PHASE = (WINDUP_MS + STRIKE_MS) / TOTAL_MS
    const val CONTACT_PHASE = (WINDUP_MS + STRIKE_MS + CONTACT_MS) / TOTAL_MS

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

    /**
     * Шаг фигуры в ударе, метры вперёд по её оси.
     *
     * <p>Без шага выпад читается замахом рукой на месте: клинок достаёт, а тело
     * стоит. Шаг считается той же функцией фазы, поэтому на 4× он так же
     * короток, как и клип.
     */
    fun lunge(phase: Float): Float = when {
        phase <= 0f -> 0f
        phase < 0.334f -> -0.04f * easeOut(phase / 0.334f)
        phase < 0.572f -> lerp(-0.04f, 0.16f, easeOut((phase - 0.334f) / 0.238f))
        phase < 0.714f -> 0.16f
        else -> lerp(0.16f, 0f, easeOut((phase - 0.714f) / 0.286f))
    }
}

/** Плавное торможение: выпад должен долетать, а не ползти равномерно. */
private fun easeOut(t: Float): Float = 1f - (1f - t) * (1f - t)

/** Разгон удара: замах медленный, а само движение резкое. */
private fun easeIn(t: Float): Float = t * t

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

/**
 * Герой: меч в правой руке. Удар — подъём клинка над головой и рубящий спуск
 * вперёд, к противнику.
 *
 * <p>Угол кисти задан не «на глаз»: меч лежит вдоль предплечья, поэтому сумма
 * поворотов плеча, локтя и кисти — это и есть направление клинка. В покое она
 * около 1.4 рад (меч смотрит вперёд на уровне пояса), в замахе — 2.35 (клинок
 * над головой), на контакте — 1.4 (клинок идёт вперёд в грудь противника).
 */
private fun heroPose(pose: Array<Quaternionf>, breath: Float, phase: Float, attacking: Boolean) {
    var shoulder = 0.05f
    // В стойке рука почти опущена: клинок висит вдоль бедра в стороне от
    // щита. Прежний сильный сгиб локтя выносил меч вперёд на уровень груди,
    // и он ложился поперёк щита — фигура читалась несущей шест.
    var elbow = 0.42f
    var wrist = 0.02f
    var twist = 0f
    var lean = 0f

    if (attacking) {
        when {
            // Замах: локоть поднимает кисть, корпус отворачивает правое плечо.
            phase < 0.334f -> {
                val t = easeOut(phase / 0.334f)
                shoulder = lerp(0.05f, 0.25f, t)
                elbow = lerp(0.42f, 1.75f, t)
                wrist = lerp(0.02f, 0.35f, t)
                twist = lerp(0f, -0.42f, t)
                lean = lerp(0f, 0.10f, t)
            }
            // Выпад: корпус доворачивается, рука распрямляется вперёд.
            phase < 0.572f -> {
                val t = easeIn((phase - 0.334f) / 0.238f)
                shoulder = lerp(0.25f, 1.30f, t)
                elbow = lerp(1.75f, 0.30f, t)
                wrist = lerp(0.35f, -0.20f, t)
                twist = lerp(-0.42f, 0.38f, t)
                lean = lerp(0.10f, -0.16f, t)
            }
            // Контакт: поза держится, иначе удар «пролетает» незамеченным.
            phase < 0.714f -> {
                shoulder = 1.30f
                elbow = 0.30f
                wrist = -0.20f
                twist = 0.38f
                lean = -0.16f
            }
            else -> {
                val t = easeOut((phase - 0.714f) / 0.286f)
                shoulder = lerp(1.30f, 0.05f, t)
                elbow = lerp(0.30f, 0.42f, t)
                wrist = lerp(-0.20f, 0.02f, t)
                twist = lerp(0.38f, 0f, t)
                lean = lerp(-0.16f, 0f, t)
            }
        }
    }

    pose[Hero.PELVIS] = euler(z = breath * 0.006f)
    pose[Hero.SPINE] = euler(x = breath * 0.010f, y = twist, z = lean)
    pose[Hero.HEAD] = euler(y = -twist * 0.45f, z = -lean * 0.5f)
    pose[Hero.SHOULDER_R] = euler(z = shoulder)
    pose[Hero.ELBOW_R] = euler(z = elbow)
    pose[Hero.WRIST_R] = euler(z = wrist)
    // Левая рука придерживает равновесие: уходит назад, когда правая бьёт.
    pose[Hero.SHOULDER_L] = euler(z = 0.18f - twist * 0.25f)
    pose[Hero.ELBOW_L] = euler(z = 0.30f)
    pose[Hero.WRIST_L] = euler(z = -0.10f)
    pose[Hero.HIP_R] = euler(z = 0.02f)
    pose[Hero.KNEE_R] = euler(z = -0.04f)
    pose[Hero.ANKLE_R] = euler(z = 0.02f)
    pose[Hero.HIP_L] = euler(z = -0.02f)
    pose[Hero.KNEE_L] = euler(z = -0.04f)
    pose[Hero.ANKLE_L] = euler(z = 0.02f)
    pose[Hero.CAPE] = euler(x = 0.05f + breath * 0.02f - lean * 0.6f)
}

/**
 * Ползун: низкий и злой. Удар — наскок и укус головой, лапы перебирают
 * волной: соседние лапы идут с разной фазой, иначе ползун шагает строем.
 */
private fun crawlerPose(
    pose: Array<Quaternionf>,
    clock: Long,
    breath: Float,
    phase: Float,
    attacking: Boolean,
) {
    var dip = 0f
    if (attacking) {
        dip = when {
            phase < 0.334f -> 0.12f * easeOut(phase / 0.334f)
            phase < 0.572f -> lerp(0.12f, -0.38f, easeIn((phase - 0.334f) / 0.238f))
            phase < 0.714f -> -0.38f
            else -> lerp(-0.38f, 0f, easeOut((phase - 0.714f) / 0.286f))
        }
    }

    pose[Crawler.BODY] = euler(z = breath * 0.010f + dip * 0.18f)
    pose[Crawler.NECK] = euler(z = -0.04f + dip * 0.55f)
    pose[Crawler.HEAD] = euler(z = -0.02f + dip * 0.45f)

    for (leg in 0 until Crawler.LEGS) {
        val bone = Crawler.FIRST_LEG + leg * Crawler.LEG_BONES
        val wave = sin(clock / 240.0 + leg * 0.9).toFloat()
        // В ударе лапы упираются: бедро отводится назад, голень держит.
        val brace = -dip * (if (leg % 2 == 0) 0.35f else 0.20f)
        pose[bone] = euler(y = wave * 0.14f + brace)
        pose[bone + 1] = euler(y = -wave * 0.18f - brace)
        pose[bone + 2] = euler(y = wave * 0.08f)
    }
}

/**
 * Страж: копьё идёт вперёд по прямой. Замах отводит руку и поднимает пятку,
 * выпад выравнивает копьё в грудь противника.
 *
 * <p>Щит на левой руке не должен кувыркаться: кисть гасит повороты плеча и
 * локтя, поэтому щит всю дорогу смотрит вперёд.
 */
private fun wardenPose(pose: Array<Quaternionf>, breath: Float, phase: Float, attacking: Boolean) {
    var shoulder = 0.10f
    var elbow = 0.28f
    var wrist = 0f
    var guard = 0.42f
    var guardElbow = 0.68f
    var twist = 0f
    var lean = 0f

    if (attacking) {
        when {
            phase < 0.334f -> {
                val t = easeOut(phase / 0.334f)
                shoulder = lerp(0.10f, -0.35f, t)
                elbow = lerp(0.28f, 0.45f, t)
                wrist = lerp(0f, 0.55f, t)
                guard = lerp(0.42f, 0.24f, t)
                guardElbow = lerp(0.68f, 0.86f, t)
                twist = lerp(0f, -0.24f, t)
                lean = lerp(0f, 0.08f, t)
            }
            phase < 0.572f -> {
                val t = easeIn((phase - 0.334f) / 0.238f)
                shoulder = lerp(-0.35f, 1.20f, t)
                elbow = lerp(0.45f, 0.10f, t)
                wrist = lerp(0.55f, -1.62f, t)
                guard = lerp(0.24f, 0.72f, t)
                guardElbow = lerp(0.86f, 0.55f, t)
                twist = lerp(-0.24f, 0.26f, t)
                lean = lerp(0.08f, -0.14f, t)
            }
            phase < 0.714f -> {
                shoulder = 1.20f
                elbow = 0.10f
                wrist = -1.62f
                guard = 0.72f
                guardElbow = 0.55f
                twist = 0.26f
                lean = -0.14f
            }
            else -> {
                val t = easeOut((phase - 0.714f) / 0.286f)
                shoulder = lerp(1.20f, 0.10f, t)
                elbow = lerp(0.10f, 0.28f, t)
                wrist = lerp(-1.62f, 0f, t)
                guard = lerp(0.72f, 0.42f, t)
                guardElbow = lerp(0.55f, 0.68f, t)
                twist = lerp(0.26f, 0f, t)
                lean = lerp(-0.14f, 0f, t)
            }
        }
    }

    pose[Warden.PELVIS] = euler(z = breath * 0.005f)
    pose[Warden.SPINE] = euler(y = twist, z = lean + breath * 0.006f)
    pose[Warden.HEAD] = euler(y = -twist * 0.5f, z = -lean * 0.4f)
    pose[Warden.SHOULDER_R] = euler(z = shoulder)
    pose[Warden.ELBOW_R] = euler(z = elbow)
    pose[Warden.WRIST_R] = euler(z = wrist)
    pose[Warden.SHOULDER_L] = euler(z = guard)
    pose[Warden.ELBOW_L] = euler(z = guardElbow)
    pose[Warden.WRIST_L] = euler(z = -(guard + guardElbow))
    pose[Warden.HIP_R] = euler(z = 0.03f)
    pose[Warden.KNEE_R] = euler(z = -0.05f)
    pose[Warden.ANKLE_R] = euler(z = 0.02f)
    pose[Warden.HIP_L] = euler(z = -0.03f)
    pose[Warden.KNEE_L] = euler(z = -0.05f)
    pose[Warden.ANKLE_L] = euler(z = 0.02f)
    pose[Warden.CAPE] = euler(x = 0.04f - lean * 0.5f)
}

/**
 * Вихрь: ядро стоит, щупальца идут волной по кругу.
 *
 * <p>Корень почти не поворачивается — фигура не должна читаться вертушкой.
 * Движение делают щупальца: у каждого своя фаза, соседние отстают, и вместе
 * получается бегущая по спирали волна.
 */
private fun wispPose(
    pose: Array<Quaternionf>,
    clock: Long,
    breath: Float,
    phase: Float,
    attacking: Boolean,
) {
    var surge = 0f
    if (attacking) {
        surge = when {
            phase < 0.334f -> -0.5f * easeOut(phase / 0.334f)
            phase < 0.572f -> lerp(-0.5f, 1.0f, easeOut((phase - 0.334f) / 0.238f))
            phase < 0.714f -> 1.0f
            else -> lerp(1.0f, 0f, easeOut((phase - 0.714f) / 0.286f))
        }
    }

    pose[Wisp.ROOT] = euler(
        y = 0.05f * sin(clock / 900.0).toFloat(),
        z = breath * 0.02f,
    )
    pose[Wisp.CORE] = euler(x = breath * 0.01f)

    for (index in 0 until Wisp.TENDRILS) {
        val bone = Wisp.FIRST_TENDRIL + index * Wisp.TENDRIL_BONES
        val wave = sin(clock / 260.0 + index * 1.05).toFloat()
        val lag = sin(clock / 260.0 + index * 1.05 - 0.9).toFloat()
        pose[bone] = euler(
            x = wave * 0.20f,
            y = wave * 0.45f,
            z = surge * 0.55f,
        )
        pose[bone + 1] = euler(
            x = lag * 0.35f,
            y = lag * 0.30f,
            z = surge * 0.35f,
        )
    }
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
