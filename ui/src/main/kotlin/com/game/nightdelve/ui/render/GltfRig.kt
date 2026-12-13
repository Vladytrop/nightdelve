package com.game.nightdelve.ui.render

import org.joml.Quaternionf
import org.joml.Vector3f
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Загрузчик фигур из glTF 2.0 (`models/hero.glb` и соседние).
 *
 * <p>Модели собирает `tools/blender/nightdelve_figures.py`: скелет — пустышки,
 * названные `<фигура>.<кость>`, части — узлы `<фигура>.<роль>.<кость>.<номер>`
 * с мешем. Соглашение о координатах то же, что в игре: фигура стоит в начале
 * координат, растёт по `Y`, смотрит в `+X`. Поэтому конвертация осей не нужна,
 * и позы `Clips.kt` работают на загруженном скелете.
 *
 * <p>Цвет вершины из файла не используется: как и у примитивов, материал части
 * задаётся её видом ([PartKind]) и палитрой боя. Растровых текстур в проекте
 * нет, а роль в имени узла — та же ступень палитры, которой фигура раскрашена
 * в спрайте.
 */
internal object GltfRig {

    private const val MODELS_DIR = "models"

    private const val CHUNK_JSON = 0x4E4F534A
    private const val CHUNK_BIN = 0x004E4942

    private const val FLOAT = 5126
    private const val UNSIGNED_BYTE = 5121
    private const val UNSIGNED_SHORT = 5123
    private const val UNSIGNED_INT = 5125

    /**
     * Порядок костей в скелете. Файл перечисляет узлы как попало, а индексы
     * костей — часть контракта `Clips.kt` и `Figures3d`: по ним задаются позы
     * удара и смерти. Поэтому скелет собирается в этом порядке, а не в файловом,
     * и совпадение с примитивами проверяет тест.
     */
    private val BONES_HERO = listOf(
        "pelvis", "spine", "head",
        "shoulder_r", "elbow_r", "wrist_r",
        "shoulder_l", "elbow_l", "wrist_l",
        "hip_r", "knee_r", "ankle_r",
        "hip_l", "knee_l", "ankle_l",
        "cape",
    )

    private val BONES_CRAWLER = buildList {
        addAll(listOf("body", "neck", "head"))
        for (leg in 0 until Crawler.LEGS) {
            addAll(listOf("leg${leg}_hip", "leg${leg}_knee", "leg${leg}_ankle"))
        }
    }

    private val BONES_WISP = buildList {
        addAll(listOf("root", "core"))
        for (index in 0 until Wisp.TENDRILS) {
            addAll(listOf("tendril$index", "tendril${index}_tip"))
        }
    }

    private val cache = HashMap<FigureKind, Mannequin>()

    /** Фигура из файла или `null`, если модели нет: тогда работает примитив. */
    fun mannequin(kind: FigureKind): Mannequin? {
        cache[kind]?.let { return it }
        val loaded = load(kind) ?: return null
        cache[kind] = loaded
        return loaded
    }

    /** Есть ли модели рядом с игрой: по этому видно, откуда взялась фигура. */
    fun available(): Boolean = FigureKind.entries.all { mannequin(it) != null }

    private fun load(kind: FigureKind): Mannequin? {
        val name = when (kind) {
            FigureKind.HERO -> "hero"
            FigureKind.CRAWLER -> "crawler"
            FigureKind.WARDEN -> "warden"
            FigureKind.WISP -> "wisp"
        }
        val bones = when (kind) {
            FigureKind.HERO, FigureKind.WARDEN -> BONES_HERO
            FigureKind.CRAWLER -> BONES_CRAWLER
            FigureKind.WISP -> BONES_WISP
        }
        val glb = readGlb(name) ?: return null

        val nodes = glb.nodes()
        val meshes = glb.maps("meshes")
        val indexOfBone = bones.withIndex().associate { it.value to it.index }
        val nodeIndexByName = nodes.mapIndexedNotNull { index, node ->
            node.string("name")?.let { it to index }
        }.toMap()

        val parents = IntArray(nodes.size) { -1 }
        nodes.forEachIndexed { index, node ->
            node.ints("children").forEach { child -> parents[child] = index }
        }

        val skeletonBones = bones.map { boneName ->
            val index = nodeIndexByName["$name.$boneName"]
                ?: error("в $name.glb нет кости $boneName")
            val node = nodes[index]
            val parentName = parents[index].takeIf { it >= 0 }
                ?.let { nodes[it].string("name") }
                ?.removePrefix("$name.")
            Bone(
                parent = parentName?.let { indexOfBone[it] } ?: -1,
                pivot = node.vector("translation") ?: Vector3f(),
            )
        }

        val parts = mutableListOf<Part>()
        for (node in nodes) {
            val meshIndex = node.int("mesh") ?: continue
            val segments = node.string("name")?.split(".") ?: continue
            // `<фигура>.<роль>.<кость>.<номер>`: кость и ступень палитры
            // записаны в имени, отдельная таблица соответствий не нужна.
            if (segments.size < 4) continue
            val bone = indexOfBone[segments[2]]
                ?: error("в $name.glb часть ${node.string("name")} висит на неизвестной кости ${segments[2]}")
            val kind = kindOfRole(segments[1])
            val offset = node.vector("translation") ?: Vector3f()
            val rest = node.quaternion("rotation") ?: Quaternionf()
            for (primitive in meshes[meshIndex].maps("primitives")) {
                parts += Part(
                    mesh = glb.mesh(primitive),
                    bone = bone,
                    offset = offset,
                    rest = rest,
                    kind = kind,
                )
            }
        }

        // Рост считается по геометрии: у загруженной фигуры его негде взять,
        // а камера и тень опираются на него.
        val measured = Mannequin(kind, Skeleton(skeletonBones), parts, height = 1f)
        return Mannequin(kind, measured.skeleton, parts, height = worldMaxY(measured))
    }

    private fun kindOfRole(role: String): PartKind = when (role) {
        "body", "cloth", "leather", "skin" -> PartKind.BODY
        "cape", "cloak" -> PartKind.CLOAK
        "metal", "steel" -> PartKind.METAL
        // Ступени стали идут от светлой брони к тёмному щиту и к провалу
        // прорези. Сведённые в один вид, они превращают фигуру в пятно.
        "metal_dark" -> PartKind.METAL_DARK
        "iron" -> PartKind.IRON
        "gold" -> PartKind.GOLD
        "accent", "rim" -> PartKind.ACCENT
        else -> PartKind.BODY
    }

    // --- glb -----------------------------------------------------------------

    private class Glb(val json: Map<String, Any?>, val bin: ByteArray) {
        fun maps(key: String): List<Map<String, Any?>> = json.maps(key)

        fun nodes() = maps("nodes")
        fun accessors() = maps("accessors")
        fun views() = maps("bufferViews")
        fun meshes() = maps("meshes")

        /**
         * Меш примитива в виде интерливенного массива: позиция и нормаль на
         * вершину. Индексы разворачиваются здесь: сцена рисует `glDrawArrays`
         * и не держит индексных буферов.
         */
        fun mesh(primitive: Map<String, Any?>): Mesh {
            val attributes = primitive["attributes"] as? Map<*, *>
                ?: error("у примитива нет атрибутов")
            @Suppress("UNCHECKED_CAST")
            val attrs = attributes as Map<String, Any?>
            val positions = floats(attrs.int("POSITION") ?: error("у примитива нет POSITION"))
            val normals = (attrs["NORMAL"] as? Double)?.toInt()?.let { floats(it) }
            val indices = (primitive["indices"] as? Double)?.toInt()?.let { ints(it) }

            val count = indices?.size ?: positions.size / 3
            val out = FloatArray(count * 6)
            for (i in 0 until count) {
                val v = indices?.get(i) ?: i
                out[i * 6] = positions[v * 3]
                out[i * 6 + 1] = positions[v * 3 + 1]
                out[i * 6 + 2] = positions[v * 3 + 2]
                if (normals != null) {
                    out[i * 6 + 3] = normals[v * 3]
                    out[i * 6 + 4] = normals[v * 3 + 1]
                    out[i * 6 + 5] = normals[v * 3 + 2]
                } else {
                    out[i * 6 + 4] = 1f
                }
            }
            return Mesh(out)
        }

        private fun floats(index: Int): FloatArray {
            val data = accessor(index)
            require(data.componentType == FLOAT) {
                "accessor $index: ждали float, а пришёл ${data.componentType}"
            }
            val out = FloatArray(data.count * data.components)
            for (i in 0 until data.count) {
                data.reader.position(i * data.stride)
                for (c in 0 until data.components) out[i * data.components + c] = data.reader.float
            }
            return out
        }

        private fun ints(index: Int): IntArray {
            val data = accessor(index)
            val out = IntArray(data.count)
            for (i in 0 until data.count) {
                data.reader.position(i * data.stride)
                out[i] = when (data.componentType) {
                    UNSIGNED_SHORT -> data.reader.short.toInt() and 0xFFFF
                    UNSIGNED_INT -> data.reader.int
                    UNSIGNED_BYTE -> data.reader.get().toInt() and 0xFF
                    else -> error("accessor $index: не индексы (${data.componentType})")
                }
            }
            return out
        }

        private class Data(
            val reader: ByteBuffer,
            val count: Int,
            val components: Int,
            val componentType: Int,
            val stride: Int,
        )

        private fun accessor(index: Int): Data {
            val accessor = accessors()[index]
            val view = views()[accessor.int("bufferView") ?: error("accessor $index без bufferView")]
            val components = when (accessor.string("type")) {
                "SCALAR" -> 1
                "VEC2" -> 2
                "VEC3" -> 3
                "VEC4" -> 4
                else -> error("accessor $index: неизвестный тип ${accessor.string("type")}")
            }
            val componentType = accessor.int("componentType") ?: FLOAT
            val count = accessor.int("count") ?: error("accessor $index без count")
            val offset = (view.int("byteOffset") ?: 0) + (accessor.int("byteOffset") ?: 0)
            val size = components * sizeOf(componentType)
            val stride = view.int("byteStride")?.takeIf { it > 0 } ?: size
            val reader = ByteBuffer.wrap(bin)
                .order(ByteOrder.LITTLE_ENDIAN)
                .apply { position(offset) }
                .slice()
                .order(ByteOrder.LITTLE_ENDIAN)
            return Data(reader, count, components, componentType, stride)
        }

        private fun sizeOf(componentType: Int): Int = when (componentType) {
            UNSIGNED_BYTE -> 1
            UNSIGNED_SHORT -> 2
            FLOAT, UNSIGNED_INT -> 4
            else -> error("accessor: неизвестный размер компоненты $componentType")
        }
    }

    private fun readGlb(name: String): Glb? {
        val bytes = GltfRig::class.java.classLoader
            .getResourceAsStream("$MODELS_DIR/$name.glb")
            ?.use { it.readBytes() }
            ?: return null
        require(bytes.size >= 20) { "$name.glb: файл короче заголовка" }
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        require(buffer.int == 0x46546C67) { "$name.glb: это не glTF (нет метки glTF)" }
        buffer.int // версия формата
        buffer.int // полная длина файла
        var json: Map<String, Any?>? = null
        var bin = ByteArray(0)
        while (buffer.remaining() >= 8) {
            val length = buffer.int
            val type = buffer.int
            if (length < 0 || length > buffer.remaining()) break
            val data = ByteArray(length)
            buffer.get(data)
            when (type) {
                CHUNK_JSON -> {
                    @Suppress("UNCHECKED_CAST")
                    json = Json.parse(String(data, Charsets.UTF_8)) as? Map<String, Any?>
                }
                CHUNK_BIN -> bin = data
            }
        }
        val parsed = json ?: error("$name.glb: нет раздела JSON")
        return Glb(parsed, bin)
    }

    // --- разбор JSON ---------------------------------------------------------

    /**
     * Разборщик на минимальный набор: объекты, массивы, строки, числа, `true`,
     * `false`, `null`. Полноценная библиотека тянет зависимость, а из glTF
     * нужны только узлы, меши и accessor'ы.
     */
    private object Json {
        fun parse(text: String): Any? {
            val cursor = Cursor(text)
            val value = cursor.value()
            cursor.skipSpace()
            require(cursor.end) { "JSON: лишние данные на позиции ${cursor.at}" }
            return value
        }

        private class Cursor(val text: String) {
            var at = 0

            val end get() = at >= text.length

            fun skipSpace() {
                while (at < text.length && text[at].isWhitespace()) at++
            }

            fun value(): Any? {
                skipSpace()
                require(!end) { "JSON: неожиданный конец" }
                return when (val c = text[at]) {
                    '{' -> obj()
                    '[' -> array()
                    '"' -> string()
                    't' -> literal("true", true)
                    'f' -> literal("false", false)
                    'n' -> literal("null", null)
                    else -> {
                        require(c == '-' || c.isDigit()) { "JSON: неожиданный символ '$c' на $at" }
                        number()
                    }
                }
            }

            private fun literal(word: String, value: Any?): Any? {
                require(text.startsWith(word, at)) { "JSON: ждали $word на $at" }
                at += word.length
                return value
            }

            private fun obj(): Map<String, Any?> {
                at++ // {
                val map = LinkedHashMap<String, Any?>()
                skipSpace()
                if (at < text.length && text[at] == '}') { at++; return map }
                while (true) {
                    skipSpace()
                    val key = string()
                    skipSpace()
                    require(text[at] == ':') { "JSON: ждали ':' на $at" }
                    at++
                    map[key] = value()
                    skipSpace()
                    require(!end) { "JSON: объект не закрыт" }
                    when (text[at]) {
                        ',' -> at++
                        '}' -> { at++; return map }
                        else -> error("JSON: ждали ',' или '}' на $at")
                    }
                }
            }

            private fun array(): List<Any?> {
                at++ // [
                val list = ArrayList<Any?>()
                skipSpace()
                if (at < text.length && text[at] == ']') { at++; return list }
                while (true) {
                    list += value()
                    skipSpace()
                    require(!end) { "JSON: массив не закрыт" }
                    when (text[at]) {
                        ',' -> at++
                        ']' -> { at++; return list }
                        else -> error("JSON: ждали ',' или ']' на $at")
                    }
                }
            }

            private fun string(): String {
                require(text[at] == '"') { "JSON: ждали строку на $at" }
                at++
                val out = StringBuilder()
                while (true) {
                    require(!end) { "JSON: строка не закрыта" }
                    when (val c = text[at++]) {
                        '"' -> return out.toString()
                        '\\' -> {
                            require(!end) { "JSON: обрыв после '\\'" }
                            when (val esc = text[at++]) {
                                '"', '\\', '/' -> out.append(esc)
                                'b' -> out.append('\b')
                                'f' -> out.append('\u000C')
                                'n' -> out.append('\n')
                                'r' -> out.append('\r')
                                't' -> out.append('\t')
                                'u' -> {
                                    out.append(text.substring(at, at + 4).toInt(16).toChar())
                                    at += 4
                                }
                                else -> error("JSON: неизвестная последовательность \\$esc")
                            }
                        }
                        else -> out.append(c)
                    }
                }
            }

            private fun number(): Double {
                val start = at
                if (text[at] == '-') at++
                while (at < text.length && (text[at].isDigit() || text[at] in ".eE+-")) at++
                return text.substring(start, at).toDouble()
            }
        }
    }

    // --- мелочи для карт -----------------------------------------------------

    private fun Map<String, Any?>.int(key: String): Int? = (this[key] as? Double)?.toInt()

    private fun Map<String, Any?>.maps(key: String): List<Map<String, Any?>> =
        (this[key] as? List<*>)?.map { it as Map<String, Any?> } ?: emptyList()

    private fun Map<String, Any?>.string(key: String): String? = this[key] as? String

    private fun Map<String, Any?>.ints(key: String): List<Int> =
        (this[key] as? List<*>)?.mapNotNull { (it as? Double)?.toInt() } ?: emptyList()

    private fun Map<String, Any?>.vector(key: String): Vector3f? {
        val list = this[key] as? List<*> ?: return null
        if (list.size < 3) return null
        return Vector3f(
            (list[0] as Double).toFloat(),
            (list[1] as Double).toFloat(),
            (list[2] as Double).toFloat(),
        )
    }

    private fun Map<String, Any?>.quaternion(key: String): Quaternionf? {
        val list = this[key] as? List<*> ?: return null
        if (list.size < 4) return null
        // glTF хранит кватернион как XYZW, как и JOML.
        return Quaternionf(
            (list[0] as Double).toFloat(),
            (list[1] as Double).toFloat(),
            (list[2] as Double).toFloat(),
            (list[3] as Double).toFloat(),
        )
    }
}
