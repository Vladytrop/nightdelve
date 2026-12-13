package com.game.nightdelve.ui.render

/**
 * Фазы удара и остановка кадра на контакте.
 *
 * <p>Фазы взяты из школьной анимации: упреждение (замах), резкий выпад,
 * короткое удержание на контакте, восстановление. Без замаха удар читается
 * телепортом, без восстановления — рывком на месте.
 *
 * <p>Одни и те же границы задают и позы в генераторе Blender (кадры снимаются
 * в середине фазы), и выбор кадра спрайта в рантайме: кадр и поза не могут
 * разъехаться.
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
     * из длительностей. По ним выбирается кадр спрайта.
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
}
