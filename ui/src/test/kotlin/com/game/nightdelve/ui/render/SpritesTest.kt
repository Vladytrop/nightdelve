package com.game.nightdelve.ui.render

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.awt.image.BufferedImage
import javax.imageio.ImageIO

/**
 * Проверки спрайтов: манифест, атласы и выбор кадра.
 *
 * <p>Атласы читаются здесь через `ImageIO`, а не через загрузчик Compose:
 * тест не должен поднимать Skia ради проверки «подошва — нижняя строка».
 * Выбор кадра проверяется на голой [SpriteSheet], без растра вовсе.
 */
class SpritesTest {

    private fun resource(name: String): BufferedImage {
        val stream = javaClass.classLoader.getResourceAsStream("sprites/$name")
            ?: error("спрайта $name нет в ресурсах")
        return stream.use { ImageIO.read(it) }
    }

    /** Манифест как данные: ячейки и клипы берутся из настоящего файла. */
    private fun manifest(): Map<String, Map<String, Any?>> {
        val text = javaClass.classLoader.getResourceAsStream("sprites/sprites.json")!!
            .use { it.readBytes().toString(Charsets.UTF_8) }
        val root = MiniJson.parse(text) as Map<*, *>
        val figures = root["figures"] as Map<*, *>
        return figures.entries.associate { (key, value) ->
            key as String to (value as Map<String, Any?>)
        }
    }

    @Test
    fun `манифест описывает все четыре фигуры`() {
        assertThat(manifest().keys).containsExactlyInAnyOrder("hero", "crawler", "warden", "wisp")
    }

    @Test
    fun `клипы идут подряд и укладываются в атлас`() {
        for ((key, entry) in manifest()) {
            val atlas = resource(entry["atlas"] as String)
            val cellWidth = (entry["cell"] as List<*>).first() as Double
            val cells = atlas.width / cellWidth.toInt()
            val sheet = SpriteSet.readSheet(entry, cells)

            assertThat(sheet.idle.start).describedAs("%s: простой с начала", key).isZero()
            assertThat(sheet.attack.start).describedAs("%s: удар после простоя", key)
                .isEqualTo(sheet.idle.start + sheet.idle.count)
            assertThat(sheet.death.start).describedAs("%s: смерть после удара", key)
                .isEqualTo(sheet.attack.start + sheet.attack.count)
            assertThat(sheet.death.start + sheet.death.count)
                .describedAs("%s: кадры лежат в атласе", key)
                .isLessThanOrEqualTo(cells)
            assertThat(sheet.cells * sheet.cellWidth)
                .describedAs("%s: атлас нарезан без остатка", key)
                .isEqualTo(atlas.width)
        }
    }

    @Test
    fun `у атласа прозрачный фон`() {
        // Фигура должна ложиться на арену, а не нести свой прямоугольник фона.
        for ((key, entry) in manifest()) {
            val image = resource(entry["atlas"] as String)
            var clear = 0
            for (y in 0 until image.height) {
                for (x in 0 until image.width) {
                    if (image.getRGB(x, y) ushr 24 == 0) clear++
                }
            }
            assertThat(clear).describedAs("%s: прозрачных пикселей", key)
                .isGreaterThan(image.width * image.height / 10)
        }
    }

    @Test
    fun `подошва и рост стоят на стоячих кадрах`() {
        for ((key, entry) in manifest()) {
            val image = resource(entry["atlas"] as String)
            val cellWidth = (entry["cell"] as List<*>).first() as Double
            val cells = image.width / cellWidth.toInt()
            val sheet = SpriteSet.readSheet(entry, cells)

            var top = Int.MAX_VALUE
            var bottom = -1
            for (index in sheet.idle.start until sheet.attack.start + sheet.attack.count) {
                val x0 = index * sheet.cellWidth
                for (y in 0 until sheet.cellHeight) {
                    for (x in x0 until x0 + sheet.cellWidth) {
                        if (image.getRGB(x, y) ushr 24 > 200) {
                            if (y < top) top = y
                            if (y > bottom) bottom = y
                        }
                    }
                }
            }

            assertThat(bottom).describedAs("%s: подошва", key).isEqualTo(sheet.foot)
            assertThat(bottom - top + 1).describedAs("%s: рост", key).isEqualTo(sheet.stand)
            assertThat(sheet.anchor).describedAs("%s: привязка внутри ячейки", key)
                .isBetween(0, sheet.cellWidth - 1)
        }
    }

    @Test
    fun `простой идёт по кругу от часов арены`() {
        val sheet = heroSheet()
        val frames = (0 until 8).map { sheet.frame(it * 180L, 0L, dead = false, deadAt = 0L, speed = 1) }
        assertThat(frames).containsExactly(0, 1, 2, 3, 0, 1, 2, 3)
    }

    @Test
    fun `удар проходит кадры по фазам и возвращается в стойку`() {
        val sheet = heroSheet()
        val at = 10_000L

        // Фазы те же, что у 3D-позы: замах, выпад, контакт, возврат.
        val windup = sheet.frame(at + 40L, at, dead = false, deadAt = 0L, speed = 1)
        val strike = sheet.frame(at + 180L, at, dead = false, deadAt = 0L, speed = 1)
        val contact = sheet.frame(at + 260L, at, dead = false, deadAt = 0L, speed = 1)
        val recover = sheet.frame(at + 360L, at, dead = false, deadAt = 0L, speed = 1)

        assertThat(listOf(windup, strike, contact, recover))
            .containsExactly(sheet.attack.start, sheet.attack.start + 1,
                sheet.attack.start + 2, sheet.attack.start + 3)

        // После клипа — снова дыхание, а не застывший последний кадр.
        val after = sheet.frame(at + 900L, at, dead = false, deadAt = 0L, speed = 1)
        assertThat(after).isLessThan(sheet.attack.start)
    }

    @Test
    fun `остановка кадра держит контактный кадр`() {
        val sheet = heroSheet()
        val at = 20_000L
        val contactFrame = sheet.frame(at + AttackTiming.hitAtMs(1), at, dead = false, deadAt = 0L, speed = 1)

        // Всё окно остановки на экране тот же кадр — иначе удар не «отпечатывается».
        for (offset in listOf(0L, AttackTiming.HIT_STOP_MS / 2, AttackTiming.HIT_STOP_MS - 1)) {
            val frame = sheet.frame(
                at + AttackTiming.hitAtMs(1) + offset, at, dead = false, deadAt = 0L, speed = 1,
            )
            assertThat(frame).isEqualTo(contactFrame)
        }
    }

    @Test
    fun `на 4х клип укладывается в тот же интервал`() {
        val sheet = heroSheet()
        val at = 30_000L
        val clipMs = AttackTiming.totalMs(4)

        // Кадры идут в том же порядке, но вчетверо быстрее: последний кадр
        // клипа на 4× — до конца клипа, а не после.
        val frames = listOf(0.2f, 0.6f, 0.9f).map { fraction ->
            sheet.frame(at + (clipMs * fraction).toLong(), at, dead = false, deadAt = 0L, speed = 4)
        }
        assertThat(frames).isSorted()
        assertThat(sheet.frame(at + clipMs, at, dead = false, deadAt = 0L, speed = 4))
            .isLessThan(sheet.attack.start)
    }

    @Test
    fun `смерть доходит до последнего кадра и остаётся там`() {
        val sheet = heroSheet()
        val died = 40_000L
        val full = sheet.death.ms.toLong()

        assertThat(sheet.frame(died + 1L, 0L, dead = true, deadAt = died, speed = 1))
            .isEqualTo(sheet.death.start)
        assertThat(sheet.frame(died + full / 2, 0L, dead = true, deadAt = died, speed = 1))
            .isBetween(sheet.death.start, sheet.death.start + sheet.death.count - 1)
        assertThat(sheet.frame(died + full, 0L, dead = true, deadAt = died, speed = 1))
            .isEqualTo(sheet.death.start + sheet.death.count - 1)
        // Спустя секунды кадр тот же: труп не дёргается.
        assertThat(sheet.frame(died + 9_000L, 0L, dead = true, deadAt = died, speed = 1))
            .isEqualTo(sheet.death.start + sheet.death.count - 1)
    }

    @Test
    fun `смерть перебивает удар`() {
        val sheet = heroSheet()
        val at = 50_000L
        val frame = sheet.frame(at + 60L, at, dead = true, deadAt = at + 60L, speed = 1)
        assertThat(frame).isEqualTo(sheet.death.start)
    }

    @Test
    fun `фигура без объявленных кадров не роняет загрузку`() {
        // Манифест может обещать больше кадров, чем нарезано: клип обрезается
        // по факту, а не падает.
        val sheet = SpriteSheet(
            cells = 2,
            cellWidth = 10,
            cellHeight = 10,
            foot = 9,
            anchor = 5,
            stand = 9,
            idle = SpriteClip(0, 4, 720),
            attack = SpriteClip(0, 4, 420),
            death = SpriteClip(0, 4, 900),
        )
        assertThat(sheet.frame(0L, 0L, dead = false, deadAt = 0L, speed = 1)).isZero()
        assertThat(sheet.frame(0L, 0L, dead = true, deadAt = 0L, speed = 1)).isEqualTo(1)
    }

    /** Ячейка и клипы настоящей фигуры героя, без растра. */
    private fun heroSheet(): SpriteSheet {
        val entry = manifest().getValue("hero")
        val image = resource(entry["atlas"] as String)
        val cellWidth = (entry["cell"] as List<*>).first() as Double
        return SpriteSet.readSheet(entry, image.width / cellWidth.toInt())
    }
}
