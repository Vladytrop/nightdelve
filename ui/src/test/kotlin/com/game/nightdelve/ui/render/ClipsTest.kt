package com.game.nightdelve.ui.render

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import kotlin.math.abs
import org.joml.Quaternionf

/**
 * Проверки клипа удара без GL: поза считается чистой функцией от времени,
 * поэтому её можно проверить обычным тестом. Кадры смотреть глазами всё
 * равно нужно, но «фазы различаются и hit-stop держит позу» ловится здесь.
 */
class ClipsTest {

    /** Насколько позы отличаются: сумма модулей разности компонент. */
    private fun distance(a: Array<Quaternionf>, b: Array<Quaternionf>): Float {
        var sum = 0f
        // Фигуры разного роста имеют разное число костей: сравниваем только
        // общие, иначе тест падает на индексе, а не на смысле.
        for (i in 0 until minOf(a.size, b.size)) {
            sum += abs(a[i].x - b[i].x) + abs(a[i].y - b[i].y) +
                abs(a[i].z - b[i].z) + abs(a[i].w - b[i].w)
        }
        return sum
    }

    @Test
    fun `удар состоит из различимых фаз`() {
        val hero = Figures3d.hero()
        val start = 10_000L
        val windup = poseFor(hero, start + 60L, start, dead = false)
        val strike = poseFor(hero, start + 200L, start, dead = false)
        val contact = poseFor(hero, start + 280L, start, dead = false)
        val rest = poseFor(hero, start + 5_000L, 0L, dead = false)

        // Замах, выпад и возврат не должны совпадать: иначе удар читается
        // телепортом руки, а не замахом.
        assertThat(distance(windup, strike)).isGreaterThan(0.2f)
        assertThat(distance(strike, contact)).isGreaterThan(0f)
        assertThat(distance(contact, rest)).isGreaterThan(0.2f)
    }

    @Test
    fun `контакт держит позу всё время остановки кадра`() {
        val hero = Figures3d.hero()
        val start = 20_000L
        val contactAt = start + AttackTiming.HIT_AT_MS.toLong()

        val atContact = poseFor(hero, contactAt, start, dead = false)
        val afterStop = poseFor(
            hero,
            AttackTiming.poseClock(contactAt + AttackTiming.HIT_STOP_MS - 1, start),
            start,
            dead = false,
        )

        // Внутри остановки поза не меняется — в этом и смысл hit-stop.
        assertThat(distance(atContact, afterStop)).isZero()
    }

    @Test
    fun `после остановки движение продолжается`() {
        val hero = Figures3d.hero()
        val start = 30_000L
        val contactAt = start + AttackTiming.HIT_AT_MS.toLong()

        val during = poseFor(hero, contactAt, start, dead = false)
        val resumed = poseFor(hero, contactAt + AttackTiming.HIT_STOP_MS + 40L, start, dead = false)

        assertThat(distance(during, resumed)).isGreaterThan(0f)
    }

    @Test
    fun `у каждого врага свой характер удара`() {
        val start = 40_000L
        val sample = start + 200L
        val crawler = poseFor(Figures3d.enemy(""), sample, start, dead = false)
        val warden = poseFor(Figures3d.enemy("frost-warden"), sample, start, dead = false)
        val wisp = poseFor(Figures3d.enemy("gale-wisp"), sample, start, dead = false)

        assertThat(distance(crawler, warden)).isGreaterThan(0f)
        assertThat(distance(warden, wisp)).isGreaterThan(0f)
        assertThat(distance(crawler, wisp)).isGreaterThan(0f)
    }

    @Test
    fun `без удара поза не прыгает между кадрами`() {
        val hero = Figures3d.hero()
        val a = poseFor(hero, 1_000L, 0L, dead = false)
        val b = poseFor(hero, 1_016L, 0L, dead = false)

        // Стойка — медленное дыхание: соседние кадры отличаются мало.
        assertThat(distance(a, b)).isLessThan(0.05f)
    }

    @Test
    fun `смерть остаётся видимой позой, а не исчезновением`() {
        val hero = Figures3d.hero()
        val alive = poseFor(hero, 2_000L, 0L, dead = false)
        val dead = poseFor(hero, 2_000L, 0L, dead = true)

        assertThat(distance(alive, dead)).isGreaterThan(0.1f)
    }

    @Test
    fun `на 4х клип удара сжимается вчетверо`() {
        assertThat(AttackTiming.totalMs(1)).isEqualTo(420L)
        assertThat(AttackTiming.totalMs(2)).isEqualTo(210L)
        assertThat(AttackTiming.totalMs(4)).isEqualTo(105L)
    }

    @Test
    fun `порядок фаз на 4х сохраняется`() {
        val hero = Figures3d.hero()
        val start = 50_000L

        // Одна и та же доля клипа на 1× и на 4× должна давать ту же позу:
        // скорость меняет длительность, а не устройство удара. Доли берутся
        // такими, чтобы длительность делилась на 4 без остатка, — иначе
        // сравнение ловит округление, а не смысл.
        for (fraction in listOf(0.2f, 0.4f, 0.6f, 0.8f)) {
            val slow = poseFor(
                hero,
                start + (AttackTiming.TOTAL_MS * fraction).toLong(),
                start,
                dead = false,
                speed = 1,
            )
            val fast = poseFor(
                hero,
                start + (AttackTiming.totalMs(4) * fraction).toLong(),
                start,
                dead = false,
                speed = 4,
            )
            assertThat(distance(slow, fast)).isLessThan(0.02f)
        }
    }

    @Test
    fun `hit-stop на 4х не суммируется`() {
        val start = 60_000L
        val contact = start + AttackTiming.hitAtMs(4)

        // Всё окно остановки поза стоит на контакте, сколько бы кадров в него
        // ни попало: окно задано от начала удара, а не копится.
        val stop = AttackTiming.hitStopMs(4)
        for (offset in listOf(0L, stop / 3, stop - 1)) {
            assertThat(AttackTiming.poseClock(contact + offset, start, 4)).isEqualTo(contact)
        }
        // Сразу после окна движение возвращается — иначе сцена «залипает».
        assertThat(AttackTiming.poseClock(contact + stop + 1, start, 4))
            .isEqualTo(contact + stop + 1)
    }

    @Test
    fun `падение начинается с текущей позы, а не со стойки`() {
        val hero = Figures3d.hero()
        val start = 70_000L
        val diedAt = start + 90L // гибель в замахе

        val aliveInWindup = poseFor(hero, diedAt, start, dead = false)
        val justDied = poseFor(hero, diedAt, start, dead = true, speed = 1, deadAt = diedAt)

        // В первый момент смерти поза та же, что была в бою: переход плавный.
        assertThat(distance(aliveInWindup, justDied)).isZero()
        assertThat(deathFall(diedAt, diedAt, 1)).isZero()
    }

    @Test
    fun `падение идёт до конца и остаётся там`() {
        val start = 80_000L
        val falling = deathFall(start + 200L, start, 1)
        val fallen = deathFall(start + 2_000L, start, 1)

        assertThat(falling).isBetween(0.01f, 0.99f)
        assertThat(fallen).isEqualTo(1f)
    }

    @Test
    fun `мёртвая фигура не дышит после гибели`() {
        val hero = Figures3d.hero()
        val diedAt = 90_000L

        // Спустя секунды после падения поза та же: фигура замерла, а не живёт.
        val a = poseFor(hero, diedAt + 3_000L, 0L, dead = true, deadAt = diedAt)
        val b = poseFor(hero, diedAt + 9_000L, 0L, dead = true, deadAt = diedAt)

        assertThat(distance(a, b)).isZero()
    }
}
