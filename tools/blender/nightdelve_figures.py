"""Генератор фигур Nightdelve в Blender.

Запуск (headless, из корня репозитория):

    blender --background --factory-startup --python tools/blender/nightdelve_figures.py

Зачем: геометрия фигур собирается один раз, нормальными инструментами
редактора (фаски, толщина ткани, гранёные клинки), а игра получает готовые
меши. В рантайме остаётся скелет, позы и клипы — движок про анимации не знает
и после подмены моделей.

Что попадает в файл:

* скелет унаследован от прежних 3D-фигур (тот код удалён в 006, T132):
  имена костей и порядок обхода сохранены. Числа в `BONES_*` — оттуда.
* каждая часть тела — отдельный узел, вложенный в узел своей кости, с мешем
  в системе координат этой кости. Загрузчик получает `Mannequin` без
  пересчёта: имя кости даёт индекс, готовые вершины — часть.
* цвет задаётся вершинными цветами, а не растровой текстурой: спека 005
  запрещает растры, и запрет при этом остаётся в силе. Живописность даёт
  не картинка, а разброс оттенка по граням и градиент освещённости.

Оси — как в игре: Y вверх, фигура смотрит в +X, вбок — Z. Поэтому при
экспорте конвертация Y-up выключается (`export_yup=False`).
"""

import json
import math
import os
import sys

import bpy
from mathutils import Euler, Matrix, Vector

MATERIAL = None

OUT_DIR = os.environ.get(
    "ND_OUT", os.path.join(os.path.dirname(os.path.abspath(__file__)), "out")
)

# --- Палитра в духе референса ---------------------------------------------
# Насыщенные цвета, у каждой фигуры свой опознавательный оттенок: по нему
# юнит узнаётся на мелком плане, где силуэт уже не читается.
PALETTES = {
    "hero": {
        "cloth": (0.100, 0.130, 0.280),   # индиго, не серый
        "cape": (0.520, 0.085, 0.100),    # алый плащ: как на референсе
        "leather": (0.240, 0.155, 0.095),
        "metal": (0.550, 0.640, 0.780),   # голубая сталь
        "metal_dark": (0.260, 0.330, 0.480),
        "gold": (0.980, 0.720, 0.220),
        "skin": (0.400, 0.280, 0.215),
        "accent": (0.380, 0.960, 1.000),  # холодная кромка
        "iron": (0.070, 0.085, 0.130),    # прорезь шлема: почти чёрное
        "rim": (0.450, 0.780, 1.000),
    },
    "crawler": {
        "cloth": (0.120, 0.170, 0.055),   # мох
        "cape": (0.120, 0.185, 0.070),
        "leather": (0.070, 0.090, 0.050),
        "metal": (0.520, 0.620, 0.250),   # панцирь, а не сталь
        "metal_dark": (0.130, 0.175, 0.060),
        "gold": (0.980, 0.790, 0.260),
        "skin": (0.300, 0.265, 0.130),
        "accent": (1.000, 0.680, 0.150),  # янтарные глаза и жвала
        "rim": (0.950, 0.720, 0.250),
    },
    "warden": {
        "cloth": (0.095, 0.170, 0.280),
        "cape": (0.235, 0.145, 0.380),    # фиолетовый плащ: стража видно издалека
        "leather": (0.170, 0.170, 0.200),
        "metal": (0.630, 0.770, 0.900),   # лёд
        "metal_dark": (0.300, 0.470, 0.620),
        "gold": (0.900, 0.830, 0.520),
        "skin": (0.190, 0.240, 0.290),
        "accent": (0.300, 0.980, 1.000),
        "iron": (0.070, 0.090, 0.130),
        "rim": (0.550, 0.950, 1.000),
    },
    "wisp": {
        "cloth": (0.075, 0.230, 0.155),
        "cape": (0.100, 0.300, 0.200),
        "leather": (0.100, 0.160, 0.115),
        "metal": (0.210, 0.520, 0.320),
        "metal_dark": (0.090, 0.300, 0.190),
        "gold": (0.720, 0.980, 0.280),
        "skin": (0.140, 0.330, 0.210),
        "accent": (0.480, 1.000, 0.420),  # кислотная зелень
        "rim": (0.600, 1.000, 0.500),
    },
}

# Направление света: сверху, слева и на зрителя — как `lightDir` в игре.
LIGHT = Vector((-0.55, 0.78, -0.32)).normalized()

# Роль части → ключ палитры. Роли те же, что `PartKind` в игре.
ROLE_KEY = {
    "BODY": "cloth",
    "CLOAK": "cape",
    "METAL": "metal",
    "GOLD": "gold",
    "ACCENT": "accent",
    "SKIN": "skin",
    "LEATHER": "leather",
    "METAL_DARK": "metal_dark",
    "IRON": "iron",
}


# --- Скелеты: пропорции подогнаны по референс-листу -----------------------
# Пропорции взяты с референс-листа: рыцарь приземистый, около четырёх голов,
# с короткими толстыми ногами и широкими плечами. Прежняя фигура была почти
# в семь голов и на игровом плане читалась тонкой палкой.
def hero_bones(pelvis_y=0.62, spine_y=0.09, neck_y=0.42):
    return [
        ("pelvis", None, (0.0, pelvis_y, 0.0)),
        ("spine", "pelvis", (0.0, spine_y, 0.0)),
        ("head", "spine", (0.0, neck_y, 0.0)),
        ("shoulder_r", "spine", (0.0, 0.27, 0.225)),
        ("elbow_r", "shoulder_r", (0.03, -0.21, 0.01)),
        ("wrist_r", "elbow_r", (0.02, -0.18, 0.0)),
        ("shoulder_l", "spine", (0.0, 0.27, -0.225)),
        ("elbow_l", "shoulder_l", (0.03, -0.21, -0.01)),
        ("wrist_l", "elbow_l", (0.02, -0.18, 0.0)),
        ("hip_r", "pelvis", (0.0, -0.03, 0.115)),
        ("knee_r", "hip_r", (0.02, -0.27, 0.0)),
        ("ankle_r", "knee_r", (0.0, -0.27, 0.0)),
        ("hip_l", "pelvis", (0.0, -0.03, -0.115)),
        ("knee_l", "hip_l", (0.02, -0.27, 0.0)),
        ("ankle_l", "knee_l", (0.0, -0.27, 0.0)),
        ("cape", "spine", (-0.06, 0.27, 0.0)),
    ]


BONES_HERO = hero_bones()
# Страж на полголовы выше героя, но так же приземист.
BONES_WARDEN = hero_bones(pelvis_y=0.68, spine_y=0.10, neck_y=0.44)


def crawler_bones():
    bones = [
        ("body", None, (0.0, 0.52, 0.0)),
        ("neck", "body", (0.30, 0.0, 0.0)),
        ("head", "neck", (0.14, -0.03, 0.0)),
    ]
    for pair, x in enumerate((0.24, 0.07, -0.10, -0.27)):
        for side in (1, -1):
            index = pair * 2 + (0 if side > 0 else 1)
            hip = f"leg{index}_hip"
            knee = f"leg{index}_knee"
            ankle = f"leg{index}_ankle"
            bones.append((hip, "body", (x, -0.05, side * 0.14)))
            bones.append((knee, hip, (0.0, 0.13, side * 0.22)))
            bones.append((ankle, knee, (0.0, -0.30, side * 0.12)))
    return bones


def wisp_bones():
    bones = [("root", None, (0.0, 1.05, 0.0)), ("core", "root", (0.0, 0.0, 0.0))]
    for index, angle in enumerate((0.0, 1.05, 2.10, 3.14, 4.19, 5.24)):
        radius = 0.17 + index * 0.010
        y = -0.02 - index * 0.02
        hip = f"tendril{index}"
        bones.append((hip, "core", (radius * math.cos(angle), y, radius * math.sin(angle))))
        bones.append(
            (f"tendril{index}_tip", hip,
             (0.26 * math.cos(angle), -0.06, 0.26 * math.sin(angle)))
        )
    return bones


BONES_CRAWLER = crawler_bones()
BONES_WISP = wisp_bones()


def joint_world(bones, name):
    """Мировая точка сустава: сумма смещений от корня к кости."""
    by_name = {b[0]: b for b in bones}
    total = Vector((0.0, 0.0, 0.0))
    current = by_name[name]
    while current is not None:
        total += Vector(current[2])
        current = by_name[current[1]] if current[1] else None
    return total


# --- Сцена и материалы ----------------------------------------------------
def reset_scene():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    return bpy.context.scene


def painted_material():
    """Один материал на все фигуры: цвет приходит из вершинного атрибута.

    Так же, как в игре: вид части задаётся не текстурой, а данными. Разница
    только в том, что тут данные запёклись в меш, а не считаются шейдером.
    """
    mat = bpy.data.materials.new("painted")
    mat.use_nodes = True
    nodes = mat.node_tree.nodes
    links = mat.node_tree.links
    bsdf = nodes["Principled BSDF"]
    bsdf.inputs["Roughness"].default_value = 0.78
    bsdf.inputs["Metallic"].default_value = 0.0
    if "Specular IOR Level" in bsdf.inputs:
        bsdf.inputs["Specular IOR Level"].default_value = 0.32
    attr = nodes.new("ShaderNodeVertexColor")
    attr.layer_name = "Col"
    attr.location = (-320, 180)
    links.new(attr.outputs["Color"], bsdf.inputs["Base Color"])
    return mat


def flat_material():
    """Материал спрайта: собственное свечение ровно вершинного цвета.

    Свет ламп поверх запёкшегося цвета давал второй, независимый шейдинг:
    край шлема уходил в тень, щит в чёрное, и квантование в палитру
    превращало это в грязь. Для спрайта форма задаётся только цветом
    вершин, поэтому рендер должен быть без света.
    """
    mat = bpy.data.materials.get("flat")
    if mat is not None:
        return mat
    mat = bpy.data.materials.new("flat")
    mat.use_nodes = True
    nodes = mat.node_tree.nodes
    links = mat.node_tree.links
    for node in list(nodes):
        nodes.remove(node)
    emission = nodes.new("ShaderNodeEmission")
    emission.location = (0, 0)
    output = nodes.new("ShaderNodeOutputMaterial")
    output.location = (300, 0)
    attr = nodes.new("ShaderNodeVertexColor")
    attr.layer_name = "Col"
    attr.location = (-300, 0)
    links.new(attr.outputs["Color"], emission.inputs["Color"])
    links.new(emission.outputs["Emission"], output.inputs["Surface"])
    return mat


def set_material(figures, material):
    """Назначить материал всем частям фигур."""
    for fig, _empties in figures:
        for obj, _bone, _role in fig.parts:
            obj.data.materials.clear()
            obj.data.materials.append(material)


# --- Примитивы ------------------------------------------------------------
# Каждая функция возвращает объект, уже повёрнутый в пространстве игры
# (Y вверх) и с назначенной ролью материала. Роль хранится в имени объекта:
# `role:bone` — так её видно и при отладке, и на экспорте.
class Fig:
    def __init__(self, name, bones, palette):
        self.name = name
        self.bones = bones
        self.palette = palette
        self.parts = []  # (object, bone name, role)
    def add(self, obj, bone, role):
        obj.name = f"{self.name}.{role.lower()}.{bone}.{len(self.parts):02d}"
        obj.data.materials.clear()
        obj.data.materials.append(MATERIAL)
        self.parts.append((obj, bone, role))
        return obj

    def joint(self, name):
        return joint_world(self.bones, name)


def _bevel(obj, width):
    if width > 0:
        mod = obj.modifiers.new("bevel", "BEVEL")
        mod.width = width
        mod.segments = 1
        mod.limit_method = "ANGLE"
    return obj


def _aim(obj, direction):
    """Развернуть местную +Z примитива вдоль направления."""
    obj.rotation_mode = "QUATERNION"
    obj.rotation_quaternion = Vector((0.0, 0.0, 1.0)).rotation_difference(
        Vector(direction).normalized()
    )
    return obj


def limb(fig, bone, a, b, r1, r2, role="BODY", verts=10, bevel=0.0, squash=1.0):
    """Усечённый конус от сустава к суставу: руки, ноги, лапы, древко."""
    a = Vector(a)
    b = Vector(b)
    d = b - a
    bpy.ops.mesh.primitive_cone_add(
        vertices=verts, radius1=r1, radius2=r2, depth=d.length,
        location=(a + b) / 2.0,
    )
    obj = bpy.context.object
    _aim(obj, d)
    if squash != 1.0:
        obj.scale = (squash, 1.0, 1.0)
    return fig.add(_bevel(obj, bevel), bone, role)


def ball(fig, bone, center, radius, role="METAL", scale=(1, 1, 1), segs=16, rings=10):
    bpy.ops.mesh.primitive_uv_sphere_add(
        segments=segs, ring_count=rings, radius=radius, location=center,
    )
    obj = bpy.context.object
    obj.scale = scale
    return fig.add(obj, bone, role)


def plate(fig, bone, a, b, half_width, thickness, role="METAL", bevel=0.006):
    """Пластина между двумя точками: набедренник, гарда, ступня."""
    a = Vector(a)
    b = Vector(b)
    d = b - a
    bpy.ops.mesh.primitive_cube_add(size=1.0, location=(a + b) / 2.0)
    obj = bpy.context.object
    obj.scale = (d.length, thickness, half_width * 2.0)
    obj.rotation_mode = "QUATERNION"
    obj.rotation_quaternion = Vector((1.0, 0.0, 0.0)).rotation_difference(d.normalized())
    return fig.add(_bevel(obj, bevel), bone, role)


# Нормаль, с которой камера смотрит на фигуру: спрайт рисуется под
# азимутом 34°. Клинок разворачивается плоскостью к этой нормали.
SPRITE_AZIMUTH = 34.0
SPRITE_ELEVATION = 10.0

# Направление, с которого камера смотрит на фигуру. Раньше здесь стоял
# азимут 51°, а камера спрайта стоит на 34°: плоскость клинка уходила от
# камеры на 32°, и вместо лезвия была видна его толщина — широкая доска.
CAMERA_FLAT = Vector((
    math.cos(math.radians(SPRITE_ELEVATION)) * math.cos(math.radians(SPRITE_AZIMUTH)),
    math.sin(math.radians(SPRITE_ELEVATION)),
    math.cos(math.radians(SPRITE_ELEVATION)) * math.sin(math.radians(SPRITE_AZIMUTH)),
)).normalized()


def blade_plane(direction):
    """Нормаль плоскости клинка: развёрнута к камере.

    Плоскость лезвия и крестовины должна быть одна: крестовина строилась
    по мировой оси Z, ложилась поперёк кадра и читалась перекладиной,
    продетой через живот.
    """
    direction = Vector(direction).normalized()
    normal = CAMERA_FLAT - direction * CAMERA_FLAT.dot(direction)
    if normal.length < 1e-4:
        normal = Vector((0.0, 0.0, 1.0)) - direction * direction.z
    return normal.normalized()


def _slab(fig, bone, start, end, width_start, width_end, thickness, normal, role):
    """Пластина между двумя точками: ширина на концах разная.

    Кубом это не собрать: у куба одна ширина и поворот задаётся одной осью,
    а клинку нужен скос к острию и плоскость, развёрнутая к камере.
    """
    start = Vector(start)
    end = Vector(end)
    axis = (end - start).normalized()
    side = axis.cross(normal).normalized()
    half = Vector(normal) * (thickness * 0.5)
    half_start = side * (width_start * 0.5)
    half_end = side * (width_end * 0.5)
    verts = [
        start - half_start - half,
        start + half_start - half,
        start + half_start + half,
        start - half_start + half,
        end - half_end - half,
        end + half_end - half,
        end + half_end + half,
        end - half_end + half,
    ]
    faces = [(3, 2, 1, 0), (4, 5, 6, 7), (0, 1, 5, 4), (1, 2, 6, 5),
             (2, 3, 7, 6), (3, 0, 4, 7)]
    mesh = bpy.data.meshes.new("slab")
    mesh.from_pydata([tuple(v) for v in verts], [], faces)
    mesh.update()
    obj = bpy.data.objects.new("slab", mesh)
    bpy.context.collection.objects.link(obj)
    # Нормали наружу: от обхода зависят и свет по граням, и квантование.
    bpy.context.view_layer.objects.active = obj
    obj.select_set(True)
    bpy.ops.object.mode_set(mode="EDIT")
    bpy.ops.mesh.select_all(action="SELECT")
    bpy.ops.mesh.normals_make_consistent(inside=False)
    bpy.ops.object.mode_set(mode="OBJECT")
    obj.select_set(False)
    return fig.add(obj, bone, role)


def box(fig, bone, center, size, role="METAL", bevel=0.008, rot=None):
    bpy.ops.mesh.primitive_cube_add(size=1.0, location=center)
    obj = bpy.context.object
    obj.scale = size
    if rot is not None:
        obj.rotation_euler = rot
    return fig.add(_bevel(obj, bevel), bone, role)


def band(fig, bone, center, major, minor, role="GOLD"):
    """Тор вокруг вертикали: пояс, обруч."""
    bpy.ops.mesh.primitive_torus_add(
        major_radius=major, minor_radius=minor, location=center,
        major_segments=20, minor_segments=6,
    )
    obj = bpy.context.object
    obj.rotation_mode = "QUATERNION"
    obj.rotation_quaternion = Vector((0.0, 0.0, 1.0)).rotation_difference(
        Vector((0.0, 1.0, 0.0))
    )
    return fig.add(obj, bone, role)


def blade(fig, bone, base, direction, length, width, taper=0.12, thickness=0.022,
          role="METAL"):
    """Клинок: пластина с двумя скосами к острию, плоскостью к камере.

    Четырёхгранная труба вдоль предплечья вставала к камере ребром, и меч
    читался тонкой серой линией на всю фигуру — «держит палку». Плоскость
    лезвия разворачивается по камере явно: тогда видно и ширину клинка,
    и скос к острию.

    Толщина — настоящая, а не «чтобы было видно»: в игре камера обходит
    фигуру, и клинок толщиной в треть ширины читался лопатой, а не мечом.
    """
    direction = Vector(direction).normalized()
    base = Vector(base)
    normal = blade_plane(direction)
    mid = base + direction * (length * 0.66)
    tip = base + direction * length
    _slab(fig, bone, base, mid, width, width * 0.90, thickness, normal, role)
    _slab(fig, bone, mid, tip, width * 0.90, width * taper, thickness * 0.72,
          normal, role)


def shield(fig, bone, wrist, center, radius, angle_from, angle_to, half_height,
           thickness=0.042, role="METAL_DARK", columns=12, rim="GOLD",
           boss=0.052, cross=None, cross_half=0.040):
    """Изогнутый щит: одно полотно по дуге вокруг вертикальной оси.

    Плоское полотно смотрит к противнику, а камера боя стоит сбоку: щит
    читался ребром — узкой полоской рядом с корпусом. Выгнутое полотно
    видно и спереди, и со стороны камеры.

    Полотно — одна сетка, а не набор пластин: у отдельных пластин соседние
    грани смотрят в разные стороны, и щит покрывался светлыми полосами,
    будто рубленый. У сетки видны только ступени света по дуге.

    Углы в плоскости XZ от оси +X в сторону -Z: вперёд и влево, как у всей
    фигуры. Края по высоте скошены к середине дуги — выходит щит, а не
    гнутая доска.
    """
    center = Vector(center)
    wrist = Vector(wrist)
    mid = (angle_from + angle_to) * 0.5
    half_span = max(1e-4, abs(angle_to - angle_from) * 0.5)

    def outline(angle):
        return 1.0 - 0.26 * abs(angle - mid) / half_span

    def point(angle, radius_k, y):
        normal = Vector((math.cos(angle), 0.0, -math.sin(angle)))
        p = center + normal * radius_k
        return (p.x, y, p.z)

    def shell(heights, radius_k, name, shell_role, shell_thickness, cols=None):
        first, last = cols if cols is not None else (0, columns - 1)
        width = max(1, last - first)
        verts = []
        for ty in heights:
            for step in range(width + 1):
                index = first + step
                a = angle_from + (angle_to - angle_from) * index / (columns - 1)
                verts.append(point(a, radius_k, center.y + ty * half_height * outline(a)))
        faces = []
        for row in range(len(heights) - 1):
            for col in range(width):
                i = row * (width + 1) + col
                faces.append((i, i + 1, i + width + 2, i + width + 1))
        mesh = bpy.data.meshes.new(name)
        mesh.from_pydata(verts, [], faces)
        mesh.update()
        obj = bpy.data.objects.new(name, mesh)
        bpy.context.scene.collection.objects.link(obj)
        if shell_thickness > 0.0:
            solid = obj.modifiers.new("thickness", "SOLIDIFY")
            solid.thickness = shell_thickness
            solid.offset = 0.0
        return fig.add(obj, bone, shell_role)

    shell((-1.0, -0.66, -0.33, 0.0, 0.33, 0.66, 1.0), radius, "shield",
          role, thickness)
    if rim is not None:
        # Окантовка идёт по всему краю: сверху, снизу и по бокам. Только
        # сверху и снизу — и щит читался полотном с обрезанными боками.
        edge = radius + thickness * 0.55
        shell((0.90, 1.0), edge, "shield_rim_top", rim, 0.020)
        shell((-1.0, -0.90), edge, "shield_rim_bottom", rim, 0.020)
        shell((-1.0, 1.0), edge, "shield_rim_left", rim, 0.020, cols=(0, 1))
        shell((-1.0, 1.0), edge, "shield_rim_right", rim, 0.020,
              cols=(columns - 2, columns - 1))

    # Умбон в середине полотна: по нему страж отличается от героя с крестом.
    normal = Vector((math.cos(mid), 0.0, -math.sin(mid)))
    if boss > 0.0:
        hub = center + normal * (radius + thickness * 0.45) + Vector((0.0, 0.010, 0.0))
        ball(fig, bone, hub, boss, "GOLD", segs=10, rings=8)
    if cross is not None:
        # Крест идёт по дуге полотна, а не плоской накладкой: накладка на
        # выгнутом щите стоит в воздухе и видна отдельной доской.
        plain = radius + thickness * 0.58
        centre = (columns - 1) // 2
        # Горизонталь: узкая полоса высоты поперёк всей дуги.
        shell((-cross_half, cross_half), plain, "shield_cross_h", cross, 0.016)
        # Вертикаль: те же высоты, но полоса из двух средних колонок.
        shell((-1.0, -0.55, 0.0, 0.55, 1.0), plain, "shield_cross_v", cross, 0.016,
              cols=(centre - 1, centre + 1))
    # Хват: перемычка от кисти к внутренней стороне полотна, иначе щит
    # висит в воздухе рядом с рукой.
    inner = center + normal * (radius - thickness * 0.9)
    limb(fig, bone, wrist, inner, 0.034, 0.026, "LEATHER", verts=8)


def cape(fig, bone, top_y, bottom_y, r_top, r_bottom, half_angle=1.15,
         columns=13, rows=8, thickness=0.022):
    """Полотно плаща: сетка по дуге за спиной, с толщиной.

    Плоская доска читается картоном, поэтому полотно выгнуто по дуге и
    расширяется книзу — как ткань, лежащая на спине.
    """
    verts = []
    for row in range(rows):
        t = row / (rows - 1)
        y = top_y + (bottom_y - top_y) * t
        radius = r_top + (r_bottom - r_top) * t
        for col in range(columns):
            # Дуга вокруг спины: центр — назад (-X), а не вбок. С центром по
            # Z полотно обхватывает фигуру и читается сарафаном.
            a = math.pi + (-half_angle + 2.0 * half_angle * col / (columns - 1))
            verts.append((radius * math.cos(a), y, radius * math.sin(a)))
    faces = []
    for row in range(rows - 1):
        for col in range(columns - 1):
            i = row * columns + col
            faces.append((i, i + 1, i + columns + 1, i + columns))
    mesh = bpy.data.meshes.new(f"{fig.name}_cape")
    mesh.from_pydata(verts, [], faces)
    mesh.update()
    obj = bpy.data.objects.new(f"{fig.name}_cape", mesh)
    bpy.context.scene.collection.objects.link(obj)
    solid = obj.modifiers.new("thickness", "SOLIDIFY")
    solid.thickness = thickness
    solid.offset = 0.0
    return fig.add(obj, bone, "CLOAK")


# --- Раскраска ступенями -------------------------------------------------
def srgb_to_linear(color):
    """sRGB-цвет в линейный: только в таком виде его понимает вершинный атрибут.

    Палитры заданы привычными sRGB-значениями (0.47 — это тёмно-красный, а
    не ярко-красный). Если писать их в атрибут без перевода, сталь светлеет
    втрое и фигура выглядит выгоревшей.
    """
    out = []
    for channel in color:
        channel = max(0.0, min(1.0, channel))
        if channel <= 0.04045:
            out.append(channel / 12.92)
        else:
            out.append(((channel + 0.055) / 1.055) ** 2.4)
    return tuple(out)


def _step(value, count):
    """Разложить плавную величину на `count` равных ступеней: 0, 1/2, 1."""
    value = max(0.0, min(0.999, value))
    return math.floor(value * count) / (count - 1)


def paint(fig, floor_min, floor_max):
    """Запечь цвет в вершинный атрибут ступенями, а не градиентом.

    Пиксель-арт не терпит плавных переходов: после уменьшения они дают
    грязную массу ближних оттенков. Поэтому и высота, и свет переводятся
    в несколько дискретных тонов. Тогда каждая плоскость получает один
    ровный цвет, и фигура читается как рисунок.

    Слоёв три:

    * высота — низ фигуры темнее (4 ступени);
    * свет по нормали — освещённые грани теплее и светлее, теневые холоднее
      (3 ступени);
    * роль материала — сталь, ткань, золото и кожа различаются по оттенку.
    """
    base_all = {key: Vector(rgb) for key, rgb in fig.palette.items()}
    span = max(1e-4, floor_max - floor_min)

    for obj, _bone, role in fig.parts:
        mesh = obj.data
        key = ROLE_KEY.get(role, "cloth")
        base = base_all[key]
        attr = mesh.color_attributes.get("Col")
        if attr is None:
            attr = mesh.color_attributes.new(name="Col", type="FLOAT_COLOR", domain="CORNER")

        for poly in mesh.polygons:
            poly.use_smooth = False
            center = poly.center
            normal = poly.normal
            height = (center.y - floor_min) / span

            # Четыре ступени по высоте: земля, бёдра, грудь, шлем.
            level = 0.55 + 0.72 * _step(height, 4)

            # Три ступени света: тень, полутень, свет. Ступень, а не
            # непрерывный косинус — иначе каждая грань получает свой оттенок
            # и меш распадается на треугольники.
            warm = _step(max(0.0, normal.dot(LIGHT)), 3)

            # Ступень тепла множит все каналы примерно одинаково. Прежний
            # сдвиг гасил синий и поднимал зелёный: тёмно-синяя сталь стража
            # после него читалась зелёной, а не стальной.
            rgb = (
                base.x * level * (1.0 + 0.22 * warm),
                base.y * level * (1.0 + 0.15 * warm),
                base.z * level * (1.0 + 0.08 * warm),
            )
            linear = srgb_to_linear(rgb)
            rgba = (linear[0], linear[1], linear[2], 1.0)
            for loop in poly.loop_indices:
                attr.data[loop].color = rgba


# --- Фигуры --------------------------------------------------------------
def build_hero(arms=None):
    """Герой. `arms` задаёт стойку явными суставами, как в спрайте.

    Без `arms` берутся суставы скелета: геометрия совпадает с игровой.
    Для спрайта поза задаётся точками, а не поворотами костей: цепочка
    поворотов непредсказуема, и меч оказывался то в голове, то за спиной.
    """
    fig = Fig("hero", BONES_HERO, PALETTES["hero"])
    pelvis = fig.joint("pelvis")
    spine = fig.joint("spine")
    head = fig.joint("head")
    shoulder_r = fig.joint("shoulder_r")
    elbow_r = fig.joint("elbow_r")
    wrist_r = fig.joint("wrist_r")
    shoulder_l = fig.joint("shoulder_l")
    elbow_l = fig.joint("elbow_l")
    wrist_l = fig.joint("wrist_l")

    if arms is not None:
        shoulder_r, elbow_r, wrist_r = (Vector(p) for p in arms["r"])
        shoulder_l, elbow_l, wrist_l = (Vector(p) for p in arms["l"])

    # Корпус: бочка, а не торс. У референса грудь и живот — один широкий
    # блок, и он держит всю фигуру.
    limb(fig, "spine", pelvis + Vector((0.0, 0.02, 0.0)), spine + Vector((0.0, 0.26, 0.0)),
         0.168, 0.192, "BODY", verts=14, bevel=0.010, squash=0.78)
    limb(fig, "spine", pelvis + Vector((0.016, 0.06, 0.0)), spine + Vector((0.0, 0.22, 0.0)),
         0.176, 0.196, "METAL", verts=14, bevel=0.012, squash=0.80)
    limb(fig, "pelvis", pelvis - Vector((0.0, 0.10, 0.0)), pelvis + Vector((0.0, 0.06, 0.0)),
         0.152, 0.168, "BODY", verts=14, bevel=0.010, squash=0.80)
    band(fig, "pelvis", pelvis + Vector((0.0, 0.01, 0.0)), 0.168, 0.022, "GOLD")
    plate(fig, "pelvis", pelvis + Vector((0.152, -0.014, -0.032)),
          pelvis + Vector((0.162, 0.016, 0.032)), 0.028, 0.034, "GOLD")

    # Шея и шлем. У референса голова — крупный шлем с крестом на куполе и
    # тёмной прорезью. Шар с капюшоном на 55 пикселях читается пятном, а
    # шлем с крестом опознаётся сразу.
    limb(fig, "head", head - Vector((0.0, 0.06, 0.0)), head + Vector((0.0, 0.02, 0.0)),
         0.070, 0.074, "LEATHER", verts=8)
    # Шлем: массивный корпус с плоским верхом, как на листе. Шар читается
    # шляпой, а у референса шлем — скошенный блок с куполом сверху.
    box(fig, "head", head + Vector((0.006, 0.075, 0.0)), (0.255, 0.255, 0.260),
        "METAL", bevel=0.030)
    ball(fig, "head", head + Vector((0.006, 0.200, 0.0)), 0.122, "METAL",
         scale=(1.0, 0.55, 1.02))
    # Прорезь: тёмная щель поперёк лица.
    box(fig, "head", head + Vector((0.126, 0.072, 0.0)), (0.060, 0.044, 0.195),
        "IRON")
    # Крест на куполе: вертикальная и горизонтальная перекладины.
    box(fig, "head", head + Vector((0.128, 0.100, 0.0)), (0.038, 0.220, 0.038), "GOLD",
        bevel=0.003)
    box(fig, "head", head + Vector((0.128, 0.140, 0.0)), (0.038, 0.038, 0.170), "GOLD",
        bevel=0.003)
    # Обруч по низу шлема.
    band(fig, "head", head + Vector((0.006, -0.020, 0.0)), 0.140, 0.017, "GOLD")

    # Руки: наплечник, плечо, локоть, предплечье, кисть.
    for tag, shoulder, elbow, wrist in (
        ("r", shoulder_r, elbow_r, wrist_r),
        ("l", shoulder_l, elbow_l, wrist_l),
    ):
        # Наплечник: плоская «миска» на плече. Крупнее головы он не должен
        # быть — иначе вокруг шлема читаются поля шляпы.
        ball(fig, f"shoulder_{tag}", shoulder + Vector((0.004, 0.006, 0.0)), 0.116,
             "METAL", scale=(1.0, 0.58, 1.06))
        limb(fig, f"shoulder_{tag}", shoulder, elbow, 0.068, 0.060, "BODY", verts=9,
             bevel=0.006)
        ball(fig, f"elbow_{tag}", elbow, 0.062, "METAL")
        # Предплечье стальное, а не тёмное: тёмная сталь на тёмно-синем
        # корпусе сливалась, и рука с мечом пропадала — на спрайте было
        # видно только висящую в воздухе крестовину.
        limb(fig, f"elbow_{tag}", elbow, wrist, 0.058, 0.050, "METAL", verts=9,
             bevel=0.006)
        ball(fig, f"wrist_{tag}", wrist, 0.060, "LEATHER", scale=(1.10, 1.0, 1.0),
             segs=10, rings=8)

    # Щит на левом предплечье: тёмно-синее полотно, золотая окантовка и
    # стальной крест — как на референсе. Выгнутое полотно, а не плоская
    # доска: камера боя смотрит сбоку, и плоский щит читался ребром.
    shield(fig, "wrist_l", wrist_l, wrist_l + Vector((-0.105, 0.005, 0.135)),
           0.300, math.radians(-14.0), math.radians(84.0), 0.262,
           thickness=0.042, role="BODY", columns=12, rim="GOLD", boss=0.0,
           cross="METAL", cross_half=0.14)

    # Ноги: короткие и толстые. У референса они почти вдвое короче корпуса.
    for tag in ("r", "l"):
        hip = fig.joint(f"hip_{tag}")
        knee = fig.joint(f"knee_{tag}")
        ankle = fig.joint(f"ankle_{tag}")
        limb(fig, f"hip_{tag}", hip, knee, 0.108, 0.094, "METAL_DARK", verts=10,
             bevel=0.008, squash=0.92)
        ball(fig, f"knee_{tag}", knee, 0.078, "METAL")
        limb(fig, f"knee_{tag}", knee, ankle, 0.090, 0.080, "METAL_DARK", verts=10,
             bevel=0.008, squash=0.92)
        plate(fig, f"ankle_{tag}", ankle + Vector((-0.052, -0.010, 0.0)),
              ankle + Vector((0.150, -0.044, 0.0)), 0.070, 0.096, "METAL_DARK")
        plate(fig, f"ankle_{tag}", ankle + Vector((0.112, -0.066, 0.0)),
              ankle + Vector((0.186, -0.074, 0.0)), 0.056, 0.086, "METAL_DARK")

    cape(fig, "cape", top_y=spine.y + 0.22, bottom_y=0.06, r_top=0.205, r_bottom=0.365,
         half_angle=1.02, thickness=0.024)

    # Меч: рукоять проходит сквозь кулак, клинок продолжает предплечье.
    # Рукоять держим по оси клинка, а не поперёк: крестовина шириной в корпус
    # читалась перекладиной, продетой через живот, а кисть оказывалась
    # сбоку от меча.
    arm = (wrist_r - elbow_r).normalized()
    normal = blade_plane(arm)
    side = arm.cross(normal).normalized()
    grip_back = wrist_r - arm * 0.115
    grip_front = wrist_r + arm * 0.055
    limb(fig, "wrist_r", grip_back, grip_front, 0.028, 0.025, "LEATHER", verts=8)
    ball(fig, "wrist_r", grip_back - arm * 0.020, 0.033, "GOLD", segs=10, rings=7)
    # Крестовина короче корпуса: она держит клинок, а не перечёркивает фигуру.
    _slab(fig, "wrist_r", grip_front - side * 0.072, grip_front + side * 0.072,
          0.046, 0.046, 0.038, normal, "GOLD")
    blade(fig, "wrist_r", grip_front, arm, 0.56, 0.074, taper=0.24, thickness=0.024)
    return fig


def build_crawler():
    fig = Fig("crawler", BONES_CRAWLER, PALETTES["crawler"])
    body = fig.joint("body")
    head = fig.joint("head")

    # Панцирь: приплюснутый купол. Высота примерно в полторы ширины меньше —
    # иначе купол читается шаром, а не спиной жука.
    shell_shift = Vector((0.04, 0.12, 0.0))
    shell_radius = 0.395
    shell_scale = (0.94, 0.62, 0.84)
    ball(fig, "body", body + shell_shift, shell_radius, "METAL",
         scale=shell_scale, segs=20, rings=12)
    ball(fig, "body", body + Vector((-0.36, 0.02, 0.0)), 0.26, "METAL_DARK",
         scale=(1.0, 0.68, 0.86), segs=16, rings=10)

    half_x = shell_radius * shell_scale[0]
    half_y = shell_radius * shell_scale[1]
    half_z = shell_radius * shell_scale[2]

    def shell_top(dx):
        """Высота поверхности купола над суставом тела при смещении `dx`."""
        ratio = max(-0.99, min(0.99, (dx - shell_shift.x) / half_x))
        return shell_shift.y + half_y * math.sqrt(1.0 - ratio * ratio)

    # Сегменты: три золотые перемычки поперёк спины. Лежат на поверхности
    # купола, а не внутри него: при прежней высоте они просвечивали только
    # крошками на макушке и не читались.
    for dx, width in ((-0.22, 0.30), (0.02, 0.44), (0.26, 0.34)):
        box(fig, "body", body + Vector((dx, shell_top(dx) - 0.020, 0.0)),
            (0.042, 0.058, width), "GOLD", bevel=0.006)

    # Голова: тёмная, крупная и вынесена вперёд за купол. Под куполом её не
    # видно, и паук читается безымянным блином.
    head_shift = Vector((0.150, -0.010, 0.0))
    ball(fig, "head", head + head_shift, 0.150, "BODY",
         scale=(1.10, 0.86, 0.94))
    ball(fig, "head", head + head_shift + Vector((0.050, -0.050, 0.0)), 0.118,
         "LEATHER", scale=(1.0, 0.66, 0.88))
    for side in (1, -1):
        # Жвала: два коротких серпа перед головой.
        limb(fig, "head", head + head_shift + Vector((0.095, 0.010, side * 0.062)),
             head + head_shift + Vector((0.180, -0.070, side * 0.115)),
             0.030, 0.008, "METAL_DARK", verts=7)
        limb(fig, "head", head + head_shift + Vector((0.105, -0.040, side * 0.066)),
             head + head_shift + Vector((0.170, -0.135, side * 0.085)),
             0.013, 0.004, "ACCENT", verts=6)
    # Глаза по передней грани и вынесены наружу сферы: внутри головы их не
    # видно, и морда читается глухой.
    for dz, r in ((0.070, 0.036), (-0.070, 0.036), (0.026, 0.024), (-0.026, 0.024)):
        ball(fig, "head", head + head_shift + Vector((0.150, 0.005, dz)), r,
             "ACCENT", segs=9, rings=7)

    # Шипы по боковому краю панциря: короткие и толстые, чтобы читались
    # зубцами на силуэте, а не крошкой на макушке.
    for index in range(6):
        angle = math.radians(-135.0 + index * 54.0)
        base = shell_shift + Vector((half_x * math.cos(angle), -0.020,
                                     half_z * math.sin(angle)))
        tip = base + Vector((0.075 * math.cos(angle), 0.080,
                             0.075 * math.sin(angle)))
        limb(fig, "body", body + base, body + tip, 0.034, 0.006, "METAL_DARK", verts=6)

    # Лапы: бедро вверх, голень вниз, ступня. Толщина важнее количества —
    # восемь тонких ниток сливаются в бахрому.
    for leg in range(8):
        pair = leg // 2
        hip = fig.joint(f"leg{leg}_hip")
        knee = fig.joint(f"leg{leg}_knee")
        ankle = fig.joint(f"leg{leg}_ankle")
        foot_x = 0.14 if pair < 2 else -0.10
        limb(fig, f"leg{leg}_hip", hip, knee, 0.066, 0.052, "BODY", verts=8, bevel=0.005)
        ball(fig, f"leg{leg}_knee", knee, 0.058, "METAL", segs=10, rings=7)
        limb(fig, f"leg{leg}_knee", knee, ankle, 0.052, 0.036, "METAL_DARK", verts=8,
             bevel=0.004)
        ball(fig, f"leg{leg}_ankle", ankle, 0.038, "METAL_DARK", segs=8, rings=6)
        limb(fig, f"leg{leg}_ankle", ankle, ankle + Vector((foot_x, -0.24, 0.0)),
             0.030, 0.018, "METAL_DARK", verts=7)
        plate(fig, f"leg{leg}_ankle", ankle + Vector((foot_x - 0.04, -0.258, 0.0)),
              ankle + Vector((foot_x + 0.04, -0.266, 0.0)), 0.038, 0.038, "METAL_DARK",
              bevel=0.004)
    return fig


# Стойка для спрайта: суставы заданы точками. Камера смотрит с +X и +Z, и
# экранная «право» приходится на -Z. Поэтому меч уходит вверх и вбок (+Z), а
# не на зрителя: направленный в камеру клинок схлопывается в точку.
STANCE_HERO = {
    # Меч опущен вниз-вперёд, как в стойке ожидания на референсе: кисть на
    # уровне бедра, клинок идёт к земле в стороне от ног. Рука при этом
    # вынесена перед корпусом: прижатая к боку, она сливалась с торсом и
    # меч висел в воздухе.
    "r": ((0.030, 0.98, 0.24), (0.150, 0.88, 0.34), (0.230, 0.74, 0.40)),
    "l": ((0.000, 0.98, -0.22), (0.030, 0.80, -0.29), (0.050, 0.63, -0.30)),
}

STANCE_WARDEN = {
    # Правая рука опущена вдоль бока и сжимает древко: копьё стоит
    # вертикально, наконечник выше шлема. Повёрнутое вдоль предплечья,
    # оно читалось тонкой палкой у лица.
    "r": ((0.020, 1.04, 0.24), (0.060, 0.90, 0.28), (0.140, 0.74, 0.28)),
    "l": ((0.000, 1.04, -0.24), (0.030, 0.88, -0.29), (0.050, 0.70, -0.30)),
}


def build_warden(arms=None):
    fig = Fig("warden", BONES_WARDEN, PALETTES["warden"])
    pelvis = fig.joint("pelvis")
    spine = fig.joint("spine")
    head = fig.joint("head")
    wrist_l = fig.joint("wrist_l")
    wrist_r = fig.joint("wrist_r")

    if arms is not None:
        _, _, wrist_r = (Vector(p) for p in arms["r"])
        _, _, wrist_l = (Vector(p) for p in arms["l"])

    limb(fig, "spine", pelvis + Vector((0.0, 0.02, 0.0)), spine + Vector((0.0, 0.32, 0.0)),
         0.168, 0.198, "BODY", verts=14, bevel=0.012, squash=0.78)
    limb(fig, "spine", pelvis + Vector((0.016, 0.07, 0.0)), spine + Vector((0.0, 0.28, 0.0)),
         0.176, 0.204, "METAL", verts=14, bevel=0.014, squash=0.80)
    limb(fig, "pelvis", pelvis - Vector((0.0, 0.12, 0.0)), pelvis + Vector((0.0, 0.06, 0.0)),
         0.156, 0.176, "METAL", verts=14, bevel=0.012, squash=0.80)
    band(fig, "pelvis", pelvis + Vector((0.0, 0.02, 0.0)), 0.182, 0.022, "GOLD")

    # Шлем стража собран так же, как у героя: блок, купол, прорезь, крест.
    # Отличие — золотой гребень, по нему стражу видно издалека.
    box(fig, "head", head + Vector((0.006, 0.075, 0.0)), (0.255, 0.255, 0.260),
        "METAL", bevel=0.030)
    ball(fig, "head", head + Vector((0.006, 0.200, 0.0)), 0.122, "METAL",
         scale=(1.0, 0.55, 1.02))
    box(fig, "head", head + Vector((0.126, 0.072, 0.0)), (0.060, 0.044, 0.195),
        "IRON")
    box(fig, "head", head + Vector((0.128, 0.100, 0.0)), (0.038, 0.220, 0.038), "GOLD",
        bevel=0.003)
    box(fig, "head", head + Vector((0.128, 0.140, 0.0)), (0.038, 0.038, 0.170), "GOLD",
        bevel=0.003)
    # Гребень: тонкая золотая пластина по хребту шлема.
    plate(fig, "head", head + Vector((-0.010, 0.215, 0.0)), head + Vector((0.010, 0.360, 0.0)),
          0.026, 0.030, "GOLD")
    band(fig, "head", head + Vector((0.006, -0.020, 0.0)), 0.140, 0.017, "GOLD")

    for tag in ("r", "l"):
        shoulder = fig.joint(f"shoulder_{tag}")
        elbow = fig.joint(f"elbow_{tag}")
        wrist = fig.joint(f"wrist_{tag}")
        if arms is not None:
            shoulder, elbow, wrist = (Vector(p) for p in arms[tag])
        ball(fig, f"shoulder_{tag}", shoulder + Vector((0.0, 0.006, 0.0)), 0.118, "METAL",
             scale=(1.0, 0.58, 1.06))
        limb(fig, f"shoulder_{tag}", shoulder, elbow, 0.064, 0.058, "BODY", verts=10,
             bevel=0.008)
        ball(fig, f"elbow_{tag}", elbow, 0.060, "METAL")
        limb(fig, f"elbow_{tag}", elbow, wrist, 0.058, 0.050, "METAL", verts=10,
             bevel=0.008)
        ball(fig, f"wrist_{tag}", wrist, 0.058, "METAL")

        hip = fig.joint(f"hip_{tag}")
        knee = fig.joint(f"knee_{tag}")
        ankle = fig.joint(f"ankle_{tag}")
        limb(fig, f"hip_{tag}", hip, knee, 0.104, 0.092, "METAL_DARK", verts=10,
             bevel=0.010, squash=0.94)
        ball(fig, f"knee_{tag}", knee, 0.076, "METAL")
        limb(fig, f"knee_{tag}", knee, ankle, 0.090, 0.080, "METAL", verts=10,
             bevel=0.010, squash=0.94)
        plate(fig, f"ankle_{tag}", ankle + Vector((-0.050, -0.010, 0.0)),
              ankle + Vector((0.145, -0.045, 0.0)), 0.062, 0.086, "METAL_DARK")
        plate(fig, f"hip_{tag}", hip + Vector((0.106, -0.14, 0.0)),
              hip + Vector((0.110, -0.32, 0.0)), 0.086, 0.032, "METAL_DARK")

    cape(fig, "cape", top_y=spine.y + 0.28, bottom_y=0.10, r_top=0.210, r_bottom=0.360,
         half_angle=1.00, thickness=0.026)

    # Щит на левом предплечье: выгнутое полотно с умбоном и золотой
    # окантовкой. Полотно прикрывает грудь и уходит влево, а не висит
    # доской сбоку: в бою видно щит, а не его ребро.
    shield(fig, "wrist_l", wrist_l, wrist_l + Vector((-0.095, 0.005, 0.125)),
           0.300, math.radians(-14.0), math.radians(84.0), 0.255,
           thickness=0.042, role="METAL_DARK")

    # Копьё в правой руке: древко стоит вертикально вдоль бока, наконечник
    # выше шлема. Собранное вдоль предплечья, оно ложилось на лицо и
    # читалось тонкой палкой — копьё узнаётся длиной и листовидным остриём,
    # а не наклоном.
    shaft_dir = Vector((0.05, 1.0, 0.14)).normalized()
    shaft_bottom = wrist_r - shaft_dir * 0.66
    shaft_top = wrist_r + shaft_dir * 0.86
    limb(fig, "wrist_r", shaft_bottom, shaft_top, 0.022, 0.020, "LEATHER", verts=8)
    # Пятка: тяжёлый наконечник снизу, чтобы древко читалось древком.
    ball(fig, "wrist_r", shaft_bottom, 0.030, "METAL_DARK", segs=8, rings=6)
    # Листовидное остриё: широкое основание и тонкий кончик.
    limb(fig, "wrist_r", shaft_top, shaft_top + shaft_dir * 0.30, 0.066, 0.005,
         "METAL", verts=4, squash=0.30)
    band(fig, "wrist_r", shaft_top + shaft_dir * 0.015, 0.030, 0.010, "GOLD")
    return fig


def build_wisp():
    fig = Fig("wisp", BONES_WISP, PALETTES["wisp"])
    core = fig.joint("core")

    # Ядро: светящаяся фигура, а не тёмная. Паук уже тёмный, и два тёмных
    # силуэта на арене путаются; дух должен читаться светлым пятном.
    ball(fig, "core", core + Vector((0.0, 0.045, 0.0)), 0.185, "ACCENT",
         scale=(0.94, 1.12, 0.94), segs=16, rings=11)
    ball(fig, "core", core + Vector((0.080, -0.020, 0.0)), 0.112, "GOLD",
         scale=(1.0, 0.92, 1.0), segs=14, rings=9)
    ball(fig, "core", core + Vector((0.140, -0.020, 0.0)), 0.056, "GOLD",
         segs=10, rings=8)

    # Кольца воронки: связывают щупальца в один вихрь, а не в пучок лап.
    # Наклон важен с двух сторон: строго горизонтальное кольцо камера видит
    # как прямую полосу поперёк тела, строго вертикальное — как обруч. Три
    # кольца наклонены к горизонту на 30 градусов и расширяются вверх.
    # Кольца воронки: дуги, открытые в сторону камеры.
    #
    # Замкнутое кольцо вокруг ядра всегда проходит перед ним, и на спрайте
    # это читалось проволокой, перерезавшей светящийся шар. Поэтому каждое
    # кольцо — дуга с разрывом, повёрнутым к камере: вихрь обвивает ядро,
    # но лицо ядра остаётся чистым.
    for index, (radius, y) in enumerate(((0.325, 0.055), (0.292, -0.070), (0.262, -0.195))):
        rot = Euler((math.radians(62.0), 0.0,
                     math.radians(50.0 + index * 16.0))).to_matrix()
        center = Vector((0.0, core.y + y, 0.0)) - CAMERA_FLAT * 0.12
        # Ближе всего к камере кольцо подходит не по мировой оси: направление
        # на камеру переводим в локальные оси кольца и там ставим разрыв.
        local_cam = rot.transposed() @ CAMERA_FLAT
        gap_at = math.atan2(local_cam.y, local_cam.x)
        gap_half = math.radians(58.0)
        steps = 14
        span = math.tau - gap_half * 2.0
        points = []
        for step in range(steps + 1):
            angle = gap_at + gap_half + span * step / steps
            points.append(center + rot @ Vector((radius * math.cos(angle),
                                                 radius * math.sin(angle), 0.0)))
        # Кольца тёмные на светящемся теле: светлые кольца на светлом фоне
        # сливались и не читались.
        for start, end in zip(points, points[1:]):
            limb(fig, "core", start, end, 0.024, 0.024, "CLOAK", verts=6)

    # Хвост: четыре струи из-под ядра, сходящиеся книзу. Щупальца по кругу
    # читались лапами, и дух путался с пауком; хвост сразу говорит «дух».
    for index in range(4):
        z = -0.070 + index * 0.047
        root = core + Vector((0.010, -0.140, z))
        reach = Vector((0.010, -0.120 - 0.012 * abs(index - 1.5), z * 0.85))
        limb(fig, "core", root, root + reach, 0.034, 0.012, "ACCENT", verts=7)
        ball(fig, "core", root + reach, 0.018, "GOLD", segs=8, rings=6)
    return fig


# --- Сборка сцены ---------------------------------------------------------
def apply_modifiers(obj):
    bpy.context.view_layer.objects.active = obj
    for mod in list(obj.modifiers):
        try:
            bpy.ops.object.modifier_apply(modifier=mod.name)
        except RuntimeError:
            obj.modifiers.remove(mod)


def assemble(fig, scene):
    """Кости — пустышки с вложенностью, части — дети своей кости.

    Это ровно та раскладка, которую ждёт загрузчик: узел кости даёт смещение
    сустава, узел части — готовые вершины в системе координат кости. Поворот
    пустышки крутит часть вокруг сустава, как `skeletonWorld` в игре.
    """
    from mathutils import Matrix

    empties = {}
    for name, parent, pivot in fig.bones:
        empty = bpy.data.objects.new(f"{fig.name}.{name}", None)
        empty.empty_display_size = 0.03
        scene.collection.objects.link(empty)
        empty.location = Vector(pivot)
        if parent is not None:
            empty.parent = empties[parent]
        empties[name] = empty

    for obj, bone, _role in fig.parts:
        apply_modifiers(obj)
        obj.data.transform(obj.matrix_world)
        obj.matrix_world = Matrix.Identity(4)
        obj.data.transform(Matrix.Translation(-joint_world(fig.bones, bone)))
        obj.parent = empties[bone]
        obj.matrix_parent_inverse = Matrix.Identity(4)
        obj.location = Vector((0.0, 0.0, 0.0))
        obj.rotation_mode = "XYZ"
    return empties


def figure_bounds(fig):
    low = math.inf
    high = -math.inf
    for obj, _bone, _role in fig.parts:
        for vertex in obj.data.vertices:
            low = min(low, vertex.co.y)
            high = max(high, vertex.co.y)
    return low, high


def figure_low(fig):
    """Низ фигуры в мире: на эту высоту опускается подошва.

    Вершины у примитивов локальные — положение и поворот задаёт объект.
    Без `matrix_world` низом оказывалась случайная деталь (у куба всегда
    -0.5), и фигура вставала на пол с чужой поправкой.
    """
    bpy.context.view_layer.update()
    low = math.inf
    for obj, _bone, _role in fig.parts:
        matrix = obj.matrix_world
        for vertex in obj.data.vertices:
            low = min(low, (matrix @ vertex.co).y)
    return low


# Поза для кадра. Только для рендера: клипы в игре считаются в `Clips.kt`, и
# ассет выгружается в позе покоя. Значения повторяют стойку героя и стража.
PREVIEW_POSE = {
    # Стойка рук задана точками в `STANCE_*`, поэтому для рук повороты не
    # нужны: они остаются нулевыми. Здесь только мелочи — колени и голова.
    "hero": {"knee_r": (0.0, 0.0, -0.04), "knee_l": (0.0, 0.0, -0.04)},
    "warden": {"knee_r": (0.0, 0.0, -0.05), "knee_l": (0.0, 0.0, -0.05)},
    "crawler": {"neck": (0.0, 0.0, -0.04), "head": (0.0, 0.0, -0.02)},
}


def apply_pose(fig, empties, pose):
    for name, angles in pose.items():
        if name in empties:
            empties[name].rotation_euler = angles


def debug_weapons(fig):
    """Куда смотрит оружие в позе: без чисел «вверх» и «вперёд» не различить.

    Берутся части на кисти: у героя это клинок, у стража — копьё. Длинная ось
    считается по крайним вершинам в мире.
    """
    for obj, bone, role in fig.parts:
        if bone != "wrist_r" or role != "METAL":
            continue
        # Направление по самой длинной хорде: крайние точки «ближе/дальше от
        # начала координат» не годятся, поза сдвигает всё тело.
        points = [obj.matrix_world @ v.co for v in obj.data.vertices]
        best = (0.0, points[0], points[0])
        for i in range(0, len(points), max(1, len(points) // 24)):
            for j in range(0, len(points), max(1, len(points) // 24)):
                d = (points[i] - points[j]).length
                if d > best[0]:
                    best = (d, points[i], points[j])
        direction = (best[1] - best[2])
        if direction.length < 1e-6:
            continue
        direction.normalize()
        print(f"ND_AIM {fig.name} {obj.name} dir=({direction.x:.2f},{direction.y:.2f},"
              f"{direction.z:.2f})")


def clear_pose(fig, empties):
    for name, _parent, _pivot in fig.bones:
        empties[name].rotation_euler = (0.0, 0.0, 0.0)


def reset_frame(fig, empties, bases):
    """Вернуть скелет в исходное положение перед кадром клипа.

    Поза ставится поверх исходной, поэтому без сброса кадры накапливались бы:
    замах следующего кадра начинался бы с позы предыдущего.
    """
    for name, _parent, _pivot in fig.bones:
        empties[name].rotation_euler = (0.0, 0.0, 0.0)
        empties[name].location = bases[name].copy()
        empties[name].scale = (1.0, 1.0, 1.0)


def tilt_root(fig, empties, angle, lift=0.0):
    """Наклонить всю фигуру вокруг ступней, а не вокруг таза.

    Вращение корневой кости поворачивает тело вокруг её точки, и фигура
    повисает в воздухе. Смещение корня возвращает ступни на пол: точка
    вращения переносится в (x, 0, z) — на линию пола под тазом.

    <p>`lift` — подъём после наклона: у повёрнутого тела середина оказывается
    под линией пола, и труп наполовину уходит в землю. Подъём на половину
    толщины корпуса кладёт его на пол, а не в пол.
    """
    root = next(name for name, parent, _pivot in fig.bones if parent is None)
    obj = empties[root]
    pivot = obj.location.copy()
    feet = Vector((pivot.x, 0.0, pivot.z))
    rot = Euler((0.0, 0.0, angle), "XYZ").to_matrix()
    delta = rot @ (pivot - feet) - (pivot - feet)
    obj.rotation_euler = (0.0, 0.0, angle)
    obj.location = pivot + delta
    obj.location.y += lift


def sink_root(fig, empties, drop):
    """Опустить всю фигуру к полу — так умирает вихрь.

    Наклон и сжатие ему не подходят: поворот круглой сферы не виден, а масштаб
    корня тянет фигуру под пол (дети костей сидят не в его локальных
    координатах). Опускание — чистый перенос и врёт меньше всего: дух оседает
    и уходит в пол.
    """
    root = next(name for name, parent, _pivot in fig.bones if parent is None)
    empties[root].location.y -= drop


# --- Кадры клипов: их выбирает рантайм, позы авторятся здесь --------------
IDLE_FRAMES = 4
ATTACK_FRAMES = 4
DEATH_FRAMES = 4
IDLE_MS = 720
ATTACK_MS = 420
DEATH_MS = 900

# Фазы, на которых снят удар, и границы, по которым рантайм выбирает кадр,
# берутся из одного набора: 0.334 / 0.572 / 0.714 — это `AttackTiming` из
# `Clips.kt` (замах 140 мс, выпад 100, контакт 60, возврат 120 при 420).
# Кадры снимаются в СЕРЕДИНЕ фазы, а не на границе: на самой границе поза
# равна соседней (в 0.714 спуск уже закончен), и в атласе появлялся дубль.
ATTACK_PHASES = (0.30, 0.55, 0.66, 0.88)
DEATH_STEPS = (0.25, 0.5, 0.75, 1.0)

# Падение повторяет 3D (`FALL_ANGLE` = 1.35): фигура должна лежать, а не
# застывать в полупоклоне. Кадр рендера шире фигуры ровно для этого — в узкий
# кадр лежащая фигура не влезает.
FALL_TILT = 1.35

# Подъём на падении: повёрнутое тело ложится серединой на линию пола и без
# подъёма уходит в землю. Четверть роста — примерно половина толщины корпуса.
FALL_LIFT = 0.24


def _lerp(a, b, t):
    return a + (b - a) * t


def _ease_out(t):
    return 1.0 - (1.0 - t) * (1.0 - t)


def _ease_in(t):
    return t * t


def hero_pose(breath=0.0, phase=0.0, attacking=False):
    """Стойка и удар героя: числа перенесены из `heroPose` в `Clips.kt`."""
    shoulder, elbow, wrist = 0.05, 0.42, 0.02
    twist = lean = 0.0

    if attacking:
        if phase < 0.334:
            t = _ease_out(phase / 0.334)
            shoulder = _lerp(0.05, 0.25, t)
            elbow = _lerp(0.42, 1.75, t)
            wrist = _lerp(0.02, 0.35, t)
            twist = _lerp(0.0, -0.42, t)
            lean = _lerp(0.0, 0.10, t)
        elif phase < 0.572:
            t = _ease_in((phase - 0.334) / 0.238)
            shoulder = _lerp(0.25, 1.05, t)
            elbow = _lerp(1.75, 0.10, t)
            wrist = _lerp(0.35, -0.45, t)
            twist = _lerp(-0.42, 0.38, t)
            lean = _lerp(0.10, -0.16, t)
        elif phase < 0.714:
            # Контакт: клинок доведён вниз-вперёд. Прямой выпад из `Clips.kt`
            # смотрит в камеру спрайта и читается спицей у шлема; рубящий
            # спуск с кистью, довёрнутой вниз, виден всей длиной лезвия.
            shoulder, elbow, wrist = 1.05, 0.10, -0.70
            twist, lean = 0.38, -0.16
        else:
            t = _ease_out((phase - 0.714) / 0.286)
            shoulder = _lerp(1.05, 0.05, t)
            elbow = _lerp(0.10, 0.42, t)
            wrist = _lerp(-0.70, 0.02, t)
            twist = _lerp(0.38, 0.0, t)
            lean = _lerp(-0.16, 0.0, t)

    return {
        "pelvis": (0.0, 0.0, breath * 0.006),
        "spine": (breath * 0.010, twist, lean),
        "head": (0.0, -twist * 0.45, -lean * 0.5),
        "shoulder_r": (0.0, 0.0, shoulder),
        "elbow_r": (0.0, 0.0, elbow),
        "wrist_r": (0.0, 0.0, wrist),
        "shoulder_l": (0.0, 0.0, 0.18 - twist * 0.25),
        "elbow_l": (0.0, 0.0, 0.30),
        "wrist_l": (0.0, 0.0, -0.10),
        "hip_r": (0.0, 0.0, 0.02),
        "knee_r": (0.0, 0.0, -0.04),
        "ankle_r": (0.0, 0.0, 0.02),
        "hip_l": (0.0, 0.0, -0.02),
        "knee_l": (0.0, 0.0, -0.04),
        "ankle_l": (0.0, 0.0, 0.02),
        "cape": (0.05 + breath * 0.02 - lean * 0.6, 0.0, 0.0),
    }


def warden_pose(breath=0.0, phase=0.0, attacking=False):
    """Стойка и удар стража: числа из `wardenPose` в `Clips.kt`."""
    shoulder, elbow, wrist = 0.10, 0.28, 0.0
    guard, guard_elbow = 0.42, 0.68
    twist = lean = 0.0

    if attacking:
        if phase < 0.334:
            t = _ease_out(phase / 0.334)
            shoulder = _lerp(0.10, -0.35, t)
            elbow = _lerp(0.28, 0.45, t)
            wrist = _lerp(0.0, 0.55, t)
            guard = _lerp(0.42, 0.24, t)
            guard_elbow = _lerp(0.68, 0.86, t)
            twist = _lerp(0.0, -0.24, t)
            lean = _lerp(0.0, 0.08, t)
        elif phase < 0.572:
            t = _ease_in((phase - 0.334) / 0.238)
            shoulder = _lerp(-0.35, 1.20, t)
            elbow = _lerp(0.45, 0.10, t)
            wrist = _lerp(0.55, -1.62, t)
            guard = _lerp(0.24, 0.72, t)
            guard_elbow = _lerp(0.86, 0.55, t)
            twist = _lerp(-0.24, 0.26, t)
            lean = _lerp(0.08, -0.14, t)
        elif phase < 0.714:
            shoulder, elbow, wrist = 1.20, 0.10, -1.62
            guard, guard_elbow = 0.72, 0.55
            twist, lean = 0.26, -0.14
        else:
            t = _ease_out((phase - 0.714) / 0.286)
            shoulder = _lerp(1.20, 0.10, t)
            elbow = _lerp(0.10, 0.28, t)
            wrist = _lerp(-1.62, 0.0, t)
            guard = _lerp(0.72, 0.42, t)
            guard_elbow = _lerp(0.55, 0.68, t)
            twist = _lerp(0.26, 0.0, t)
            lean = _lerp(-0.14, 0.0, t)

    return {
        "pelvis": (0.0, 0.0, breath * 0.005),
        "spine": (0.0, twist, lean + breath * 0.006),
        "head": (0.0, -twist * 0.5, -lean * 0.4),
        "shoulder_r": (0.0, 0.0, shoulder),
        "elbow_r": (0.0, 0.0, elbow),
        "wrist_r": (0.0, 0.0, wrist),
        "shoulder_l": (0.0, 0.0, guard),
        "elbow_l": (0.0, 0.0, guard_elbow),
        "wrist_l": (0.0, 0.0, -(guard + guard_elbow)),
        "hip_r": (0.0, 0.0, 0.03),
        "knee_r": (0.0, 0.0, -0.05),
        "ankle_r": (0.0, 0.0, 0.02),
        "hip_l": (0.0, 0.0, -0.03),
        "knee_l": (0.0, 0.0, -0.05),
        "ankle_l": (0.0, 0.0, 0.02),
        "cape": (0.04 - lean * 0.5, 0.0, 0.0),
    }


def crawler_pose(clock=0.0, breath=0.0, phase=0.0, attacking=False):
    """Ползун: числа из `crawlerPose` в `Clips.kt`."""
    dip = 0.0
    if attacking:
        if phase < 0.334:
            dip = 0.12 * _ease_out(phase / 0.334)
        elif phase < 0.572:
            dip = _lerp(0.12, -0.38, _ease_in((phase - 0.334) / 0.238))
        elif phase < 0.714:
            dip = -0.38
        else:
            dip = _lerp(-0.38, 0.0, _ease_out((phase - 0.714) / 0.286))

    pose = {
        "body": (0.0, 0.0, breath * 0.010 + dip * 0.18),
        "neck": (0.0, 0.0, -0.04 + dip * 0.55),
        "head": (0.0, 0.0, -0.02 + dip * 0.45),
    }
    for leg in range(8):
        wave = math.sin(clock / 240.0 + leg * 0.9)
        brace = -dip * (0.35 if leg % 2 == 0 else 0.20)
        pose[f"leg{leg}_hip"] = (0.0, wave * 0.14 + brace, 0.0)
        pose[f"leg{leg}_knee"] = (0.0, -wave * 0.18 - brace, 0.0)
        pose[f"leg{leg}_ankle"] = (0.0, wave * 0.08, 0.0)
    return pose


def wisp_pose(clock=0.0, breath=0.0, phase=0.0, attacking=False):
    """Вихрь: числа из `wispPose` в `Clips.kt`."""
    surge = 0.0
    if attacking:
        if phase < 0.334:
            surge = -0.5 * _ease_out(phase / 0.334)
        elif phase < 0.572:
            surge = _lerp(-0.5, 1.0, _ease_out((phase - 0.334) / 0.238))
        elif phase < 0.714:
            surge = 1.0
        else:
            surge = _lerp(1.0, 0.0, _ease_out((phase - 0.714) / 0.286))

    pose = {
        "root": (0.0, 0.05 * math.sin(clock / 900.0), breath * 0.02),
        "core": (breath * 0.01, 0.0, 0.0),
    }
    for index in range(6):
        wave = math.sin(clock / 260.0 + index * 1.05)
        lag = math.sin(clock / 260.0 + index * 1.05 - 0.9)
        pose[f"tendril{index}"] = (wave * 0.20, wave * 0.45, surge * 0.55)
        pose[f"tendril{index}_tip"] = (lag * 0.35, lag * 0.30, surge * 0.35)
    return pose


def pose_of(name, clock=0.0, breath=0.0, phase=0.0, attacking=False):
    if name == "hero":
        return hero_pose(breath, phase, attacking)
    if name == "warden":
        return warden_pose(breath, phase, attacking)
    if name == "crawler":
        return crawler_pose(clock, breath, phase, attacking)
    return wisp_pose(clock, breath, phase, attacking)


# Кого роняет смерть: у вихря нет ног, ему наклон не нужен — он опадает
# щупальцами и гаснет в игре.
DEATH_BONES = {
    "hero": ("pelvis", "spine", "head"),
    "warden": ("pelvis", "spine", "head"),
    "crawler": ("body", "neck", "head"),
    "wisp": ("core",),
}
DEATH_ANGLES = (-0.18, 0.26, 0.55)

# У кого в руке длинное оружие: на падении кисть доворачивается на угол
# наклона тела, и клинок ложится вдоль корпуса, а не свисает сквозь пол.
DEATH_WEAPON = ("hero", "warden")


def death_overlay(pose, name, t):
    for bone, angle in zip(DEATH_BONES[name], DEATH_ANGLES):
        x, y, z = pose.get(bone, (0.0, 0.0, 0.0))
        pose[bone] = (x + angle * t, y, z)
    if name in DEATH_WEAPON:
        # Доворот больше наклона тела: клинок не просто перестаёт смотреть
        # вниз, а ложится вдоль земли. Ровно на угле наклона он остаётся
        # под сорок градусов к полу и протыкает его на кадре.
        x, y, z = pose.get("wrist_r", (0.0, 0.0, 0.0))
        pose["wrist_r"] = (x, y, z + 2.05 * t)
    return pose


def clip_frames(name):
    """Все кадры фигуры по порядку: клип, поза, наклон, подъём, опускание.

    Порядок важен: по нему считается смещение клипа в атласе, и его же
    читает рантайм из манифеста.
    """
    frames = []
    for index in range(IDLE_FRAMES):
        breath = math.sin(2.0 * math.pi * index / IDLE_FRAMES)
        clock = index * (IDLE_MS / IDLE_FRAMES)
        frames.append(("idle", pose_of(name, clock=clock, breath=breath), 0.0, 0.0, 0.0))
    for phase in ATTACK_PHASES:
        frames.append((
            "attack",
            pose_of(name, clock=phase * ATTACK_MS, phase=phase, attacking=True),
            0.0, 0.0, 0.0,
        ))
    tilt = 0.0 if name == "wisp" else -FALL_TILT
    lift = 0.0 if name == "wisp" else FALL_LIFT
    drop = 0.42 if name == "wisp" else 0.0
    for step in DEATH_STEPS:
        base = pose_of(name)
        frames.append((
            "death",
            death_overlay(base, name, step),
            tilt * step,
            lift * step,
            drop * step,
        ))
    return frames


# --- Свет, земля, камера: кадр в духе референса ---------------------------
def build_stage(scene):
    """Тёплый закатный свет, зелёная земля и холодный подсвет.

    Референс не тёмный: там насыщенный тёплый свет и цветная земля. Наши
    фигуры на чёрном фоне выглядели серым пластиком именно из-за сцены, а не
    из-за геометрии.
    """
    ground = bpy.data.materials.new("ground")
    ground.use_nodes = True
    bsdf = ground.node_tree.nodes["Principled BSDF"]
    bsdf.inputs["Base Color"].default_value = (0.135, 0.195, 0.080, 1.0)
    bsdf.inputs["Roughness"].default_value = 0.95

    bpy.ops.mesh.primitive_plane_add(size=40.0, location=(0.0, 0.0, 0.0))
    floor = bpy.context.object
    floor.name = "ground"
    floor.rotation_euler = (math.radians(-90.0), 0.0, 0.0)
    floor.data.materials.append(ground)

    # Солнце спереди-сверху: фигуры повёрнуты к зрителю, и свет сзади оставлял
    # бы лица в тени. Тёплый оттенок — как на референсе.
    sun_data = bpy.data.lights.new("sun", type="SUN")
    sun_data.energy = 2.1
    sun_data.angle = math.radians(5.0)
    sun_data.color = (1.0, 0.84, 0.60)
    sun = bpy.data.objects.new("sun", sun_data)
    scene.collection.objects.link(sun)
    sun.rotation_mode = "QUATERNION"
    # Свет светит вдоль своей локальной -Z, поэтому ось -Z и совмещается с
    # направлением луча. Совмещение +Z разворачивало солнце снизу вверх:
    # фигура оказывалась в тени собственной геометрии.
    sun.rotation_quaternion = Vector((0.0, 0.0, -1.0)).rotation_difference(
        Vector((-0.46, -0.74, -0.49)).normalized()
    )

    # Контровой свет сзади: ободок по кромкам, без него силуэт слипается.
    rim_data = bpy.data.lights.new("rim", type="SUN")
    rim_data.energy = 1.1
    rim_data.angle = math.radians(9.0)
    rim_data.color = (0.55, 0.85, 1.0)
    rim = bpy.data.objects.new("rim", rim_data)
    scene.collection.objects.link(rim)
    rim.rotation_mode = "QUATERNION"
    rim.rotation_quaternion = Vector((0.0, 0.0, -1.0)).rotation_difference(
        Vector((0.62, -0.42, 0.66)).normalized()
    )

    # Холодная заливка спереди: без неё тени уходят в чёрное.
    fill_data = bpy.data.lights.new("fill", type="AREA")
    fill_data.energy = 150.0
    fill_data.size = 7.0
    fill_data.color = (0.48, 0.66, 0.92)
    fill = bpy.data.objects.new("fill", fill_data)
    scene.collection.objects.link(fill)
    fill.location = (5.0, 2.6, 5.0)
    fill.rotation_mode = "QUATERNION"
    fill.rotation_quaternion = Vector((0.0, 0.0, -1.0)).rotation_difference(
        (Vector((0.0, 1.0, 0.0)) - fill.location).normalized()
    )

    # Мир: не чёрный, а сумеречный — он даёт цвет теням.
    world = bpy.data.worlds.new("dusk")
    scene.world = world
    world.use_nodes = True
    bg = world.node_tree.nodes["Background"]
    bg.inputs[0].default_value = (0.075, 0.115, 0.095, 1.0)
    bg.inputs[1].default_value = 1.4
    return floor


def figure_points(fig):
    """Все вершины фигуры в мире: по ним считается кадр и габариты."""
    bpy.context.view_layer.update()
    points = []
    for obj, _bone, _role in fig.parts:
        if obj.hide_render:
            continue
        matrix = obj.matrix_world
        points.extend(matrix @ vertex.co for vertex in obj.data.vertices)
    return points


def frame_camera(scene, points, azimuth_deg, elevation_deg, lens=55.0, fill=0.80):
    """Камера по габаритам: фигура занимает заданную долю кадра.

    Подбор дистанции на глаз каждый раз даёт обрезанную голову или пустую
    землю. Габариты берутся по вершинам, поэтому кадр не зависит от того,
    насколько широко раскинулись руки в позе.
    """
    xs = [p.x for p in points]
    ys = [p.y for p in points]
    zs = [p.z for p in points]
    center = Vector(((min(xs) + max(xs)) / 2.0,
                     (min(ys) + max(ys)) / 2.0,
                     (min(zs) + max(zs)) / 2.0))
    radius = max(
        (Vector((x, y, z)) - center).length
        for x in (min(xs), max(xs))
        for y in (min(ys), max(ys))
        for z in (min(zs), max(zs))
    )

    yaw = math.radians(azimuth_deg)
    pitch = math.radians(elevation_deg)
    direction = Vector((math.cos(pitch) * math.cos(yaw),
                        math.sin(pitch),
                        math.cos(pitch) * math.sin(yaw)))

    camera_data = bpy.data.cameras.new("cam")
    camera_data.lens = lens
    # Вертикальный сенсор: кадр портретный, и высота фигуры важнее ширины.
    camera_data.sensor_fit = "VERTICAL"
    camera_data.sensor_height = 24.0
    vertical = 2.0 * math.atan(camera_data.sensor_height / (2.0 * lens))
    distance = radius / (math.tan(vertical / 2.0) * fill)

    eye = center + direction * distance
    forward = (center - eye).normalized()
    right = forward.cross(Vector((0.0, 1.0, 0.0))).normalized()
    up = right.cross(forward).normalized()

    camera = bpy.data.objects.new("cam", camera_data)
    scene.collection.objects.link(camera)
    camera.matrix_world = Matrix((
        (right.x, up.x, -forward.x, eye.x),
        (right.y, up.y, -forward.y, eye.y),
        (right.z, up.z, -forward.z, eye.z),
        (0.0, 0.0, 0.0, 1.0),
    ))
    scene.camera = camera
    return camera


def drop_camera(scene):
    if scene.camera is not None:
        bpy.data.objects.remove(scene.camera, do_unlink=True)


def setup_render(scene, width=1600, height=900, samples=64, transparent=False):
    for engine in ("BLENDER_EEVEE_NEXT", "BLENDER_EEVEE", "BLENDER_WORKBENCH"):
        try:
            scene.render.engine = engine
            break
        except TypeError:
            continue
    scene.render.resolution_x = width
    scene.render.resolution_y = height
    # Прозрачный фон задаётся здесь же: предыдущий вызов сбрасывал его, и
    # спрайт получал непрозрачную землю вместо силуэта.
    scene.render.film_transparent = transparent
    if hasattr(scene, "eevee"):
        scene.eevee.taa_render_samples = samples
    # Стандартный тонмаппинг ближе к нашему шейдеру, чем AgX.
    scene.view_settings.view_transform = "Standard"
    scene.view_settings.look = "None"
    scene.view_settings.exposure = 0.0
    scene.render.image_settings.file_format = "PNG"


def export_glb(fig, filepath):
    """Экспорт фигуры в glTF: только её объекты, без земли и света.

    Конвертация Y-up выключена: фигура уже в системе игры. Имена узлов —
    имена костей, поэтому загрузчик находит их без таблицы соответствий.

    Фигуры в сцене расставлены в ряд для листа спрайтов, а в игре каждая
    стоит в начале координат. Поэтому перед экспортом корневая кость
    возвращается на место: по высоте — с поправкой на пол, по остальным осям —
    в исходный пивот. Иначе в игре фигура оказывалась сдвинутой вбок.
    """
    root_name, _parent, pivot = fig.bones[0]
    floor = getattr(fig, "floor_y", pivot[1])
    bpy.data.objects[f"{fig.name}.{root_name}"].location = Vector((pivot[0], floor, pivot[2]))

    bpy.ops.object.select_all(action="DESELECT")
    for obj in bpy.data.objects:
        if obj.name.startswith(f"{fig.name}."):
            obj.select_set(True)
    active = next(o for o in bpy.data.objects if o.select_get())
    bpy.context.view_layer.objects.active = active

    wanted = dict(
        filepath=filepath,
        export_format="GLB",
        use_selection=True,
        export_apply=True,
        export_yup=False,
        export_cameras=False,
        export_lights=False,
        export_extras=True,
        export_vertex_color="ACTIVE",
        export_all_vertex_colors=False,
    )
    known = {p.identifier for p in bpy.ops.export_scene.gltf.get_rna_type().properties}
    kwargs = {key: value for key, value in wanted.items() if key in known}
    bpy.ops.export_scene.gltf(**kwargs)


# --- Главный цикл ---------------------------------------------------------
def main():
    global MATERIAL
    out_dir = OUT_DIR
    os.makedirs(out_dir, exist_ok=True)
    models_dir = os.path.join(out_dir, "models")
    os.makedirs(models_dir, exist_ok=True)

    scene = reset_scene()
    MATERIAL = painted_material()

    # Третье поле — ставится ли фигура на пол. Вихрь висит над ареной,
    # и опускать его подошвой было бы некуда.
    builders = [
        ("hero", lambda: build_hero(STANCE_HERO), True),
        ("crawler", build_crawler, True),
        ("warden", lambda: build_warden(STANCE_WARDEN), True),
        ("wisp", build_wisp, False),
    ]

    # `ND_ONLY=hero` прогоняет одну фигуру: кадры клипов смотрят глазами по
    # одной, а полный прогон — минуты. На результат для остальных не влияет.
    only = os.environ.get("ND_ONLY", "")
    if only:
        wanted = {name.strip() for name in only.split(",") if name.strip()}
        builders = [item for item in builders if item[0] in wanted]

    figures = []
    for name, builder, stand in builders:
        fig = builder()
        # Раскраска идёт до привязки к костям: там вершины ещё в мировых
        # координатах, и градиент по высоте считается от пола фигуры.
        low, high = figure_bounds(fig)
        paint(fig, low, high)
        empties = assemble(fig, scene)
        root = next(b[0] for b in fig.bones if b[1] is None)
        # Пивот между ступнями: подошва ставится ровно на землю. Двигаем
        # корень, а не меши, — иначе части съезжают со своих суставов.
        if stand:
            empties[root].location.y -= figure_low(fig)
        # Куда корень встал по высоте: экспорт возвращает фигуру с этой
        # поправкой, а не с исходным пивотом, иначе подошва уходит в пол.
        fig.floor_y = empties[root].location.y
        print(f"ND_FLOOR {fig.name} low={low:.4f} root={fig.floor_y:.4f}")
        figures.append((fig, empties))

    # Раскладка в ряд по боковой оси Z: фигуры смотрят в +X, камера спереди.
    spacing = {"hero": 0.0, "crawler": 1.30, "warden": 2.45, "wisp": 3.35}
    for fig, empties in figures:
        offset = Vector((0.0, 0.0, spacing[fig.name] - 1.65))
        for name, parent, _pivot in fig.bones:
            if parent is None:
                empties[name].location += offset
        apply_pose(fig, empties, PREVIEW_POSE.get(fig.name, {}))
        debug_weapons(fig)

    build_stage(scene)
    spacing = {"hero": 0.0, "crawler": 1.30, "warden": 2.45, "wisp": 3.35}
    setup_render(scene)

    # Общий лист: кадр по всем фигурам сразу.
    sheet_points = []
    for fig, _empties in figures:
        sheet_points.extend(figure_points(fig))
    frame_camera(scene, sheet_points, azimuth_deg=38.0, elevation_deg=17.0,
                 lens=64.0, fill=0.94)

    png = os.path.join(out_dir, "figures_blender.png")
    scene.render.filepath = png
    bpy.ops.render.render(write_still=True)

    # Крупные планы: на общем листе фигуры мелкие, и детали не разглядеть.
    # Фон прозрачный: пиксельный проход сам обводит силуэт и кладёт фон.
    shot_dir = os.path.join(out_dir, "figures")
    os.makedirs(shot_dir, exist_ok=True)
    pixel_dir = os.path.join(out_dir, "pixel")
    os.makedirs(pixel_dir, exist_ok=True)
    sprite_dir = os.path.join(out_dir, "sprites")
    os.makedirs(sprite_dir, exist_ok=True)
    frame_dir = os.path.join(out_dir, "frames")
    os.makedirs(frame_dir, exist_ok=True)
    manifest = {"figures": {}}
    scene.render.film_transparent = True

    pixel_paths = []
    ground = bpy.data.objects.get("ground")
    # Земля в спрайт не входит: у спрайта прозрачный фон, а обводка силуэта
    # считает границу по альфе. Плоскость земли делала альфу непрозрачной
    # везде, и контур не находился.
    if ground is not None:
        ground.hide_render = True
    # Спрайт рисуется плоским материалом: цвет вершин без влияния ламп.
    set_material(figures, flat_material())
    for fig, empties in figures:
        for other, _e in figures:
            visible = other.name == fig.name
            for obj, _bone, _role in other.parts:
                obj.hide_render = not visible
            for name, _parent, _pivot in other.bones:
                bpy.data.objects[f"{other.name}.{name}"].hide_render = not visible
        drop_camera(scene)
        setup_render(scene, width=430, height=760, transparent=True)
        frame_camera(scene, figure_points(fig), azimuth_deg=SPRITE_AZIMUTH,
                     elevation_deg=SPRITE_ELEVATION,
                     lens=82.0, fill=0.97)
        beauty = os.path.join(shot_dir, f"{fig.name}.png")
        scene.render.filepath = beauty
        bpy.ops.render.render(write_still=True)

        # Пиксельный проход: из этого же кадра получается спрайт для листа.
        palette = pixelate.build_palette(fig.palette)
        target = os.path.join(pixel_dir, f"{fig.name}.png")
        size = pixelate.pixelate(beauty, target, palette, target_height=96, scale=6)
        pixel_paths.append(target)
        print(f"ND_PIXEL {fig.name} {size[0]}x{size[1]} px")

        # Кадры клипов для игры. Снимаются в одном кадре камеры на все клипы:
        # если кадрировать каждый клип отдельно, стоячая фигура и лежащая
        # окажутся разного размера, и на смерти фигура «прыгнет» масштабом.
        bases = {name: empties[name].location.copy() for name, _p, _piv in fig.bones}
        frames = clip_frames(fig.name)
        # Камера кадрируется по стоячим кадрам. Лежащая фигура растягивает
        # габариты вдвое, и все стоячие кадры вышли бы вдвое мельче — на
        # арене это видно сразу: спрайт перестаёт быть пиксель-артом.
        stand_points = []
        for clip, pose, tilt, lift, drop in frames:
            if clip == "death":
                continue
            reset_frame(fig, empties, bases)
            apply_pose(fig, empties, pose)
            stand_points.extend(figure_points(fig))

        drop_camera(scene)
        # Кадр шире фигуры: падение укладывает её поперёк, и в узкий кадр
        # она не влезает. Ширина кратна шагу пикселя, иначе reshape в
        # `pixelate.downscale` не сходится.
        setup_render(scene, width=896, height=760, transparent=True)
        frame_camera(scene, stand_points, azimuth_deg=SPRITE_AZIMUTH,
                     elevation_deg=SPRITE_ELEVATION, lens=82.0, fill=0.97)
        frame_paths = []
        for index, (_clip, pose, tilt, lift, drop) in enumerate(frames):
            reset_frame(fig, empties, bases)
            apply_pose(fig, empties, pose)
            if tilt:
                tilt_root(fig, empties, tilt, lift)
            if drop:
                sink_root(fig, empties, drop)
            path = os.path.join(frame_dir, f"{fig.name}_{index:02d}.png")
            scene.render.filepath = path
            bpy.ops.render.render(write_still=True)
            frame_paths.append(path)

        atlas = os.path.join(sprite_dir, f"{fig.name}.png")
        # Привязка по стоячим кадрам: клипы идут в атласе в порядке idle,
        # attack, death, поэтому лежащие кадры — последние.
        standing = list(range(IDLE_FRAMES + ATTACK_FRAMES))
        info = pixelate.sprite_strip(frame_paths, atlas, palette,
                                     target_height=96, anchor_frames=standing)
        entry = {
            "atlas": f"{fig.name}.png",
            "cell": info["cell"],
            "foot": info["foot"],
            "anchor": info["anchor"],
            "stand": info["stand"],
            "clips": {},
        }
        start = 0
        for clip, count, ms in (
            ("idle", IDLE_FRAMES, IDLE_MS),
            ("attack", ATTACK_FRAMES, ATTACK_MS),
            ("death", DEATH_FRAMES, DEATH_MS),
        ):
            entry["clips"][clip] = {"start": start, "count": count, "ms": ms}
            start += count
        manifest["figures"][fig.name] = entry
        print(f"ND_ATLAS {fig.name} cell={info['cell']} foot={info['foot']} "
              f"anchor={info['anchor']} frames={len(frame_paths)}")

        # Фигура возвращается в стойку: дальше лист и экспорт в позе покоя.
        reset_frame(fig, empties, bases)

    sprites_manifest = os.path.join(sprite_dir, "sprites.json")
    with open(sprites_manifest, "w", encoding="utf-8") as handle:
        json.dump(manifest, handle, ensure_ascii=False, indent=2)
    print(f"ND_SPRITES {sprite_dir}")

    sheet_path = os.path.join(out_dir, "figures_pixel.png")
    sheet_size = pixelate.sheet(pixel_paths, sheet_path, gap=10, scale=4)
    print(f"ND_SHEET {sheet_path} {sheet_size[0]}x{sheet_size[1]}")

    # Экспорт — в позе покоя: клипы считает игра, а не файл модели.
    # Материал возвращается к обычному: в glb нужен освещаемый, а плоский
    # эмиссионный оставил бы модель самосветящейся в игре.
    set_material(figures, MATERIAL)
    total_parts = 0
    total_tris = 0
    for fig, empties in figures:
        clear_pose(fig, empties)
        for obj, _bone, _role in fig.parts:
            obj.data.calc_loop_triangles()
            total_tris += len(obj.data.loop_triangles)
        total_parts += len(fig.parts)
        export_glb(fig, os.path.join(models_dir, f"{fig.name}.glb"))

    print(f"ND_RESULT png={png} models={models_dir} parts={total_parts} "
          f"tris={total_tris} bones={sum(len(f.bones) for f, _ in figures)}")


if __name__ == "__main__":
    sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
    import pixelate

    main()
