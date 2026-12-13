package com.game.nightdelve.ui.render

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.io.InputStream
import javax.imageio.ImageIO
import kotlin.math.ceil

/**
 * Спрайты фигур: атлас кадров, манифест и выбор кадра по часам арены.
 *
 * <p>Кадры печёт генератор Blender (`tools/blender/nightdelve_figures.py`):
 * позы авторятся там же, где геометрия. Рантайм позу не считает — он выбирает
 * готовый кадр, поэтому на арене стоит ровно то, что видно на листе спрайтов.
 *
 * <p>Манифест `sprites.json` лежит рядом с атласами и описывает контракт
 * ассетов: размер ячейки, строку подошвы, точку привязки, порядок кадров и
 * длительность клипов. Без него генератор и игра снова были бы связаны кодом.
 */
internal class SpriteSet(private val figures: Map<String, SpriteFigure>) {

    fun figure(key: String): SpriteFigure? = figures[key]

    val size: Int get() = figures.size

    val keys: Set<String> get() = figures.keys

    companion object {
        private const val DIR = "sprites"
        private const val MANIFEST = "sprites.json"

        /**
         * Ключ атласа для врага. Совпадает с `Figures.enemy`, но живёт здесь:
         * спрайтовый путь не должен зависеть от запасных плоских фигур.
         */
        fun keyOf(enemyId: String): String = when (enemyId) {
            "frost-warden" -> "warden"
            "gale-wisp" -> "wisp"
            else -> "crawler"
        }

        /**
         * Читает манифест и атласы из ресурсов. `null` — спрайтов нет вообще:
         * арена тогда показывает плоские фигуры из `Figures.kt`.
         *
         * <p>Битый атлас одной фигуры не тянет за собой остальные: у неё
         * остаётся плоский вид, у прочих — спрайт.
         */
        fun load(): SpriteSet? {
            val text = resource(MANIFEST)?.use { it.readBytes().toString(Charsets.UTF_8) }
                ?: return null
            val root = runCatching { MiniJson.parse(text) as? Map<String, Any?> }.getOrNull()
                ?: return null
            val section = root["figures"] as? Map<String, Any?> ?: return null

            val figures = LinkedHashMap<String, SpriteFigure>()
            for ((key, raw) in section) {
                val entry = raw as? Map<String, Any?> ?: continue
                val figure = runCatching { readFigure(entry) }
                    .onFailure { println("Спрайт $key не загрузился: ${it.message}") }
                    .getOrNull()
                if (figure != null) figures[key] = figure
            }
            return if (figures.isEmpty()) null else SpriteSet(figures)
        }

        /** Ячейка и клипы из манифеста: без растра, чтобы проверялось тестом. */
        fun readSheet(entry: Map<String, Any?>, cells: Int): SpriteSheet {
            val cell = entry.ints("cell")
            require(cell.size == 2) { "ячейка не задана" }
            val clips = entry["clips"] as? Map<String, Any?> ?: error("нет клипов")
            return SpriteSheet(
                cells = cells,
                cellWidth = cell[0],
                cellHeight = cell[1],
                foot = entry.int("foot") ?: (cell[1] - 1),
                anchor = entry.int("anchor") ?: (cell[0] / 2),
                stand = entry.int("stand") ?: ((entry.int("foot") ?: (cell[1] - 1)) + 1),
                idle = clip(clips, "idle"),
                attack = clip(clips, "attack"),
                death = clip(clips, "death"),
            )
        }

        private fun readFigure(entry: Map<String, Any?>): SpriteFigure {
            val atlasName = entry.string("atlas") ?: error("нет имени атласа")
            val atlas = resource(atlasName)?.use { readImage(it) }
                ?: error("$atlasName: файла нет")
            return SpriteFigure(
                atlas = atlas,
                sheet = readSheet(entry, cells = (atlas.width / entry.ints("cell").first())
                    .coerceAtLeast(1)),
            )
        }

        private fun clip(clips: Map<String, Any?>, name: String): SpriteClip {
            val raw = clips[name] as? Map<String, Any?> ?: error("нет клипа $name")
            return SpriteClip(
                start = raw.int("start") ?: 0,
                count = (raw.int("count") ?: 1).coerceAtLeast(1),
                ms = (raw.int("ms") ?: 1).coerceAtLeast(1),
            )
        }

        private fun readImage(stream: InputStream): ImageBitmap {
            val image = ImageIO.read(stream) ?: error("PNG не прочитан")
            return image.toComposeImageBitmap()
        }

        private fun resource(name: String): InputStream? =
            SpriteSet::class.java.classLoader.getResourceAsStream("$DIR/$name")

        private fun Map<String, Any?>.int(key: String): Int? = (this[key] as? Double)?.toInt()

        private fun Map<String, Any?>.ints(key: String): List<Int> =
            (this[key] as? List<*>)?.mapNotNull { (it as? Double)?.toInt() } ?: emptyList()

        private fun Map<String, Any?>.string(key: String): String? = this[key] as? String
    }
}

/** Клип в атласе: где кадры и сколько клип длится по часам боя. */
internal data class SpriteClip(val start: Int, val count: Int, val ms: Int)

/**
 * Геометрия атласа и клипы: всё, что нужно, чтобы выбрать кадр.
 *
 * <p>Отдельно от растра: кадр — чистая функция от часов, и это проверяется
 * тестом без графического контекста.
 */
internal class SpriteSheet(
    /** Кадров в полосе. Манифест может обещать больше, чем нарезано. */
    val cells: Int,
    val cellWidth: Int,
    val cellHeight: Int,
    /** Номер строки подошвы: по ней фигура встаёт на пол арены. */
    val foot: Int,
    /** Колонка середины стоячей фигуры: лежащая фигура ячейку расширяет. */
    val anchor: Int,
    /** Рост стоячей фигуры: от него считается масштаб, а не от низа ячейки. */
    val stand: Int,
    val idle: SpriteClip,
    val attack: SpriteClip,
    val death: SpriteClip,
) {

    /** Высота стоячей фигуры в логических пикселях: от неё считается масштаб. */
    val standHeight: Int get() = stand

    /**
     * Кадр атласа на этот момент боя.
     *
     * <p>Считается только из часов арены, момента удара, смерти и скорости
     * боя — ни времени системы, ни случайности: одинаковый бой даёт одинаковые
     * кадры.
     *
     * <p>Смерть перебивает удар: гибель посреди выпада не должна оставлять
     * фигуру в позе замаха.
     */
    fun frame(clock: Long, attackAt: Long, dead: Boolean, deadAt: Long, speed: Int): Int {
        if (dead) {
            // `deadAt == 0` — фигура была мертва до начала показа: сразу
            // последний кадр, иначе труп дёргался бы на каждом перерисовывании.
            val full = (death.ms * AttackTiming.scale(speed)).toLong().coerceAtLeast(1L)
            val elapsed = if (deadAt > 0L) (clock - deadAt).coerceIn(0L, full) else full
            val step = ceil(elapsed.toFloat() / full * death.count).toInt() - 1
            return clipFrame(death, step)
        }

        val clipMs = (attack.ms * AttackTiming.scale(speed)).toLong().coerceAtLeast(1L)
        if (attackAt > 0L && clock - attackAt < clipMs) {
            // Фазы те же, что у 3D-позы: замах, выпад, контакт, возврат. Кадры
            // сняты в середине каждой фазы, поэтому кадр выбирается по той же
            // границе, по которой поза меняет формулу.
            val pose = AttackTiming.poseClock(clock, attackAt, speed)
            val phase = AttackTiming.phase(pose, attackAt, speed)
            val step = when {
                phase < AttackTiming.WINDUP_PHASE -> 0
                phase < AttackTiming.STRIKE_PHASE -> 1
                phase < AttackTiming.CONTACT_PHASE -> 2
                else -> 3
            }
            return clipFrame(attack, step)
        }

        // Простой: кадры дыхания идут по кругу от часов арены. Шаг не привязан
        // к моменту боя, поэтому обе фигуры дышат вразнобой.
        val frameMs = (idle.ms / idle.count).coerceAtLeast(1)
        val step = ((clock / frameMs) % idle.count).toInt()
        return clipFrame(idle, step)
    }

    private fun clipFrame(clip: SpriteClip, step: Int): Int {
        val local = step.coerceIn(0, clip.count - 1)
        return (clip.start + local).coerceIn(0, cells - 1)
    }
}

/** Фигура целиком: геометрия с клипами и сам атлас. */
internal class SpriteFigure(val atlas: ImageBitmap, val sheet: SpriteSheet) {
    val cells: Int get() = sheet.cells
    val cellWidth: Int get() = sheet.cellWidth
    val cellHeight: Int get() = sheet.cellHeight
    val foot: Int get() = sheet.foot
    val anchor: Int get() = sheet.anchor
    val standHeight: Int get() = sheet.standHeight

    fun frame(clock: Long, attackAt: Long, dead: Boolean, deadAt: Long, speed: Int): Int =
        sheet.frame(clock, attackAt, dead, deadAt, speed)
}
