package com.game.nightdelve.ui.render

import org.assertj.core.api.Assertions.assertThat
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Test
import kotlin.math.abs

/**
 * Геометрия фигур без GL: где стоит ступня, куда уходит кисть, что меч висит
 * на руке, а не рядом. Кадр глазами всё равно нужен, но «нога в полу»,
 * «меч оторвался» и «вихрь крутится целиком» ловятся здесь.
 */
class Figures3dTest {

    private fun distance(a: Array<Quaternionf>, b: Array<Quaternionf>): Float {
        var sum = 0f
        for (i in 0 until minOf(a.size, b.size)) {
            sum += abs(a[i].x - b[i].x) + abs(a[i].y - b[i].y) +
                abs(a[i].z - b[i].z) + abs(a[i].w - b[i].w)
        }
        return sum
    }

    @Test
    fun `фигуры стоят на полу, а не висят над ним`() {
        for (mannequin in Figures3d.all().filter { it.kind != FigureKind.WISP }) {
            val stand = poseFor(mannequin, 5_000L, 0L, dead = false)
            val floor = worldMinY(mannequin, stand)
            assertThat(floor)
                .describedAs("низ фигуры %s", mannequin.kind)
                .isBetween(-0.02f, 0.03f)
        }
    }

    @Test
    fun `в ударе ноги не проваливаются сквозь пол`() {
        val hero = Figures3d.hero()
        val start = 10_000L
        for (fraction in listOf(0.15f, 0.45f, 0.60f, 0.9f)) {
            val clock = start + (AttackTiming.TOTAL_MS * fraction).toLong()
            val pose = poseFor(hero, clock, start, dead = false)
            assertThat(worldMinY(hero, pose))
                .describedAs("фаза %.2f", fraction)
                .isBetween(-0.03f, 0.05f)
        }
    }

    @Test
    fun `вихрь висит над ареной`() {
        val wisp = Figures3d.enemy("gale-wisp")
        val stand = poseFor(wisp, 5_000L, 0L, dead = false)
        assertThat(worldMinY(wisp, stand)).isGreaterThan(0.2f)
    }

    @Test
    fun `у ползуна восемь лап и каждая растёт от корпуса`() {
        val crawler = Figures3d.enemy("")
        assertThat(crawler.skeleton.bones).hasSize(3 + Crawler.LEGS * Crawler.LEG_BONES)
        for (leg in 0 until Crawler.LEGS) {
            val hip = Crawler.FIRST_LEG + leg * Crawler.LEG_BONES
            assertThat(crawler.skeleton.bones[hip].parent)
                .describedAs("лапа %d", leg)
                .isEqualTo(Crawler.BODY)
            // Три кости подряд: бедро, голень, ступня. Лапа не может
            // закончиться в воздухе, не дойдя до сустава.
            assertThat(crawler.skeleton.bones[hip + 1].parent).isEqualTo(hip)
            assertThat(crawler.skeleton.bones[hip + 2].parent).isEqualTo(hip + 1)
        }
    }

    @Test
    fun `меч длинный и висит на кисти`() {
        val hero = Figures3d.hero()
        val onWrist = hero.parts.filter { it.bone == Hero.WRIST_R && it.kind == PartKind.METAL }
        assertThat(onWrist).isNotEmpty()
        // Клинок — самая длинная часть на кисти: полтора метра от сустава.
        assertThat(onWrist.maxOf { it.mesh.maxY() }).isGreaterThan(0.9f)
    }

    @Test
    fun `рука в ударе идёт к противнику, а не от него`() {
        val hero = Figures3d.hero()
        val start = 20_000L
        val idle = wristAt(hero, poseFor(hero, 5_000L, 0L, dead = false))
        val windup = wristAt(hero, poseFor(hero, start + 60L, start, dead = false))
        val contact = wristAt(
            hero,
            poseFor(hero, start + AttackTiming.HIT_AT_MS.toLong(), start, dead = false),
        )

        // Авторская ось +X — вперёд: в ней фигура смотрит на противника.
        assertThat(windup.x).isLessThan(idle.x)
        assertThat(contact.x).isGreaterThan(idle.x + 0.15f)
        assertThat(contact.x).isGreaterThan(windup.x + 0.15f)
    }

    @Test
    fun `клинок в замахе поднят, на контакте смотрит вперёд`() {
        val hero = Figures3d.hero()
        val start = 30_000L
        val windup = poseFor(hero, start + 60L, start, dead = false)
        val contact = poseFor(hero, start + AttackTiming.HIT_AT_MS.toLong(), start, dead = false)

        // Меч лежит вдоль предплечья: его направление — это -Y в системе кисти.
        val raised = bladeDirection(hero, windup)
        val thrust = bladeDirection(hero, contact)
        assertThat(raised.y).isGreaterThan(0.4f)
        assertThat(thrust.x).isGreaterThan(0.7f)
        assertThat(thrust.y).isLessThan(raised.y)
    }

    @Test
    fun `острие клинка на контакте достаёт до противника`() {
        val hero = Figures3d.hero()
        val start = 32_000L
        val contact = poseFor(hero, start + AttackTiming.HIT_AT_MS.toLong(), start, dead = false)
        val wrist = wristAt(hero, contact)
        val tip = Vector3f(wrist).add(Vector3f(bladeDirection(hero, contact)).mul(1.13f))

        // Полтора метра от сустава: острие должно быть далеко впереди тела.
        assertThat(tip.x).isGreaterThan(1.2f)
        assertThat(tip.y).isBetween(0.6f, 2.1f)
    }

    @Test
    fun `вихрь не вращается целиком`() {
        val wisp = Figures3d.enemy("gale-wisp")
        val a = poseFor(wisp, 1_000L, 0L, dead = false)
        val b = poseFor(wisp, 9_000L, 0L, dead = false)

        // Корень — только лёгкое покачивание: полного оборота нет.
        assertThat(abs(a[Wisp.ROOT].y)).isLessThan(0.1f)
        assertThat(abs(b[Wisp.ROOT].y)).isLessThan(0.1f)
        // А щупальца двигаются: иначе вихрь стоит столбом.
        assertThat(distance(a, b)).isGreaterThan(0.2f)
    }

    @Test
    fun `части ссылаются на существующие кости`() {
        for (mannequin in Figures3d.all()) {
            val count = mannequin.skeleton.bones.size
            for (part in mannequin.parts) {
                assertThat(part.bone).isBetween(0, count - 1)
            }
        }
    }

    private fun wristAt(mannequin: Mannequin, pose: Array<Quaternionf>): Vector3f =
        boneWorld(mannequin, Hero.WRIST_R, pose).getTranslation(Vector3f())

    private fun bladeDirection(mannequin: Mannequin, pose: Array<Quaternionf>): Vector3f =
        boneWorld(mannequin, Hero.WRIST_R, pose).transformDirection(Vector3f(0f, -1f, 0f))
}
