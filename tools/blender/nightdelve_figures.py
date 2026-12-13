"""Генератор фигур Nightdelve в Blender.

Запуск (headless, из корня репозитория):

    blender --background --factory-startup --python tools/blender/nightdelve_figures.py

Зачем: геометрия фигур собирается один раз, нормальными инструментами
редактора (фаски, толщина ткани, гранёные клинки), а игра получает готовые
меши. В рантайме остаётся скелет, позы и клипы — движок про анимации не знает
и после подмены моделей.

Что попадает в файл:

* скелет тот же, что в `Figures3d.kt`: имена костей совпадают, порядок
  обхода — тоже. Числа в `BONES_*` переписаны оттуда один в один.
* каждая часть тела — отдельный узел, вложенный в узел своей кости, с мешем
  в системе координат этой кости. Загрузчик получает `Mannequin` без
  пересчёта: имя кости даёт индекс, готовые вершины — часть.
* цвет задаётся вершинными цветами, а не растровой текстурой: спека 005
  запрещает растры, и запрет при этом остаётся в силе. Живописность даёт
  не картинка, а разброс оттенка по граням и градиент освещённости.

Оси — как в игре: Y вверх, фигура смотрит в +X, вбок — Z. Поэтому при
экспорте конвертация Y-up выключается (`export_yup=False`).
"""

import math
import os
import sys

import bpy
from mathutils import Matrix, Vector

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


# --- Скелеты: переписаны из Figures3d.kt ----------------------------------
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


def blade(fig, bone, base, direction, length, width, taper=0.12, thickness=0.22):
    """Клинок: ромб в сечении, широкий по вертикали и тонкий вбок.

    Конус из четырёх вершин даёт ромб с равными диагоналями — это доска.
    Сжатие поперечной оси делает лезвие плоским, как у настоящего меча.
    """
    direction = Vector(direction).normalized()
    base = Vector(base)
    mid = base + direction * (length * 0.62)
    tip = base + direction * length
    limb(fig, bone, base, mid, width * 0.52, width * 0.42, "METAL", verts=4,
         squash=thickness)
    limb(fig, bone, mid, tip, width * 0.42, width * taper, "METAL", verts=4,
         squash=thickness)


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

            # Цвет считается в sRGB, как заданы палитры, и только потом
            # переводится в линейный для атрибута.
            rgb = (
                base.x * level * (1.0 + 0.40 * warm),
                base.y * level * (1.0 + 0.24 * warm),
                base.z * level * (1.0 - 0.16 * warm + 0.26 * (1.0 - warm)),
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
        limb(fig, f"elbow_{tag}", elbow, wrist, 0.058, 0.050, "METAL_DARK", verts=9,
             bevel=0.006)
        ball(fig, f"wrist_{tag}", wrist, 0.060, "LEATHER", scale=(1.10, 1.0, 1.0),
             segs=10, rings=8)

    # Щит на левом предплечье: тёмно-синее полотно, золотая окантовка и
    # стальной крест — как на референсе. Строится от точки кисти, поэтому
    # висит на руке, а не рядом с ней.
    shield_x = wrist_l.x + 0.060
    shield_z = wrist_l.z - 0.030
    plate(fig, "wrist_l", Vector((shield_x, wrist_l.y - 0.26, shield_z)),
          Vector((shield_x, wrist_l.y + 0.26, shield_z)), 0.170, 0.048,
          "BODY", bevel=0.010)
    for offset in (0.148, -0.148):
        plate(fig, "wrist_l", Vector((shield_x + 0.010, wrist_l.y - 0.272, shield_z + offset)),
              Vector((shield_x + 0.010, wrist_l.y + 0.272, shield_z + offset)), 0.022,
              0.044, "GOLD")
    # Крест на щите: вертикаль во всю высоту и горизонталь по центру.
    plate(fig, "wrist_l", Vector((shield_x + 0.032, wrist_l.y - 0.012, shield_z)),
          Vector((shield_x + 0.032, wrist_l.y + 0.012, shield_z)), 0.225, 0.036, "METAL")
    plate(fig, "wrist_l", Vector((shield_x + 0.032, wrist_l.y - 0.205, shield_z)),
          Vector((shield_x + 0.032, wrist_l.y + 0.205, shield_z)), 0.036, 0.036, "METAL")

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

    # Меч: клинок продолжает предплечье, а не мировую ось X. Иначе поза,
    # сгибающая руку, уводит клинок вверх — в игре он собран вдоль кости.
    arm = (wrist_r - elbow_r).normalized()
    side = Vector((0.0, 0.0, 1.0))
    limb(fig, "wrist_r", wrist_r - arm * 0.110, wrist_r + arm * 0.040, 0.026, 0.023,
         "LEATHER", verts=8)
    ball(fig, "wrist_r", wrist_r - arm * 0.130, 0.032, "GOLD", segs=10, rings=7)
    guard_at = wrist_r + arm * 0.045
    plate(fig, "wrist_r", guard_at - side * 0.135, guard_at + side * 0.135, 0.032, 0.060,
          "GOLD")
    blade(fig, "wrist_r", guard_at, arm, 0.62, 0.130, taper=0.18, thickness=0.26)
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
    # уровне бедра, клинок идёт к земле в стороне от ног. Поднятый меч
    # раздувал габарит кадра, и фигура становилась мелкой.
    "r": ((0.020, 0.98, 0.22), (0.100, 0.94, 0.30), (0.185, 0.74, 0.38)),
    "l": ((0.000, 0.98, -0.22), (0.030, 0.80, -0.29), (0.050, 0.63, -0.30)),
}

STANCE_WARDEN = {
    "r": ((0.020, 1.05, 0.24), (0.100, 0.92, 0.30), (0.130, 1.10, 0.34)),
    "l": ((0.000, 1.05, -0.24), (0.030, 0.88, -0.29), (0.050, 0.70, -0.30)),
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

    # Щит на левом предплечье: полотно, умбон, окантовка. Висит снаружи
    # руки, а не перед грудью: иначе закрывает корпус целиком.
    shield_z = wrist_l.z - 0.130
    plate(fig, "wrist_l", Vector((wrist_l.x + 0.070, wrist_l.y - 0.24, shield_z)),
          Vector((wrist_l.x + 0.070, wrist_l.y + 0.26, shield_z)), 0.165, 0.044,
          "METAL_DARK", bevel=0.010)
    # Умболь и окантовка: золото по синему полотну, как у героя, но с
    # умбоном вместо креста — по нему страж отличается от героя.
    ball(fig, "wrist_l", Vector((wrist_l.x + 0.104, wrist_l.y + 0.01, shield_z)), 0.052,
         "GOLD", scale=(0.45, 1.0, 1.0))
    for offset in (0.144, -0.144):
        plate(fig, "wrist_l", Vector((wrist_l.x + 0.078, wrist_l.y - 0.252, shield_z + offset)),
              Vector((wrist_l.x + 0.078, wrist_l.y + 0.272, shield_z + offset)), 0.018,
              0.038, "GOLD")

    # Копьё в правой руке: древко вдоль предплечья, наконечник впереди.
    # Как и меч, оно собрано вдоль кости, а не вдоль мировой оси.
    arm = (wrist_r - fig.joint("elbow_r")).normalized()
    shaft_start = wrist_r - arm * 0.34
    shaft_end = wrist_r + arm * 0.46
    limb(fig, "wrist_r", shaft_start, shaft_end, 0.019, 0.019, "LEATHER", verts=8)
    limb(fig, "wrist_r", shaft_end, shaft_end + arm * 0.16, 0.036, 0.004, "METAL",
         verts=4, squash=0.45)
    band(fig, "wrist_r", wrist_r + arm * 0.02, 0.025, 0.007, "GOLD")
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
    for index, (radius, y) in enumerate(((0.250, 0.050), (0.205, -0.070), (0.160, -0.190))):
        bpy.ops.mesh.primitive_torus_add(
            major_radius=radius, minor_radius=0.016, location=(0.0, core.y + y, 0.0),
            major_segments=22, minor_segments=5,
        )
        ring = bpy.context.object
        ring.rotation_euler = (
            math.radians(62.0), 0.0, math.radians(50.0 + index * 16.0)
        )
        # Кольца тёмные на светящемся теле: светлые кольца на светлом фоне
        # сливались и не читались.
        fig.add(ring, "core", "CLOAK")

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
    """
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

    builders = [
        ("hero", lambda: build_hero(STANCE_HERO), 0.0),
        ("crawler", build_crawler, 0.0),
        ("warden", lambda: build_warden(STANCE_WARDEN), 0.0),
        ("wisp", build_wisp, 0.0),
    ]

    figures = []
    for name, builder, _ in builders:
        fig = builder()
        # Раскраска идёт до привязки к костям: там вершины ещё в мировых
        # координатах, и градиент по высоте считается от пола фигуры.
        low, high = figure_bounds(fig)
        paint(fig, low, high)
        empties = assemble(fig, scene)
        root = next(b[0] for b in fig.bones if b[1] is None)
        # Пивот между ступнями: подошва ставится ровно на землю. Двигаем
        # корень, а не меши, — иначе части съезжают со своих суставов.
        empties[root].location.y -= low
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
    for fig, _empties in figures:
        for other, _e in figures:
            visible = other.name == fig.name
            for obj, _bone, _role in other.parts:
                obj.hide_render = not visible
            for name, _parent, _pivot in other.bones:
                bpy.data.objects[f"{other.name}.{name}"].hide_render = not visible
        drop_camera(scene)
        setup_render(scene, width=430, height=760, transparent=True)
        frame_camera(scene, figure_points(fig), azimuth_deg=34.0, elevation_deg=10.0,
                     lens=82.0, fill=0.97)
        beauty = os.path.join(shot_dir, f"{fig.name}.png")
        scene.render.filepath = beauty
        bpy.ops.render.render(write_still=True)

        # Пиксельный проход: из этого же кадра получается спрайт.
        palette = pixelate.build_palette(fig.palette)
        target = os.path.join(pixel_dir, f"{fig.name}.png")
        size = pixelate.pixelate(beauty, target, palette, target_height=96, scale=6)
        pixel_paths.append(target)
        print(f"ND_PIXEL {fig.name} {size[0]}x{size[1]} px")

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
