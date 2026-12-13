"""Пиксельная постобработка рендера: контур, ограниченная палитра, ступени.

Зачем отдельным шагом, а не настройкой рендера: у стиля из референса три
признака, и ни один не получается сам из уменьшения разрешения.

* **Контур.** Силуэт обведён тёмной линией, и внутри детали тоже разделены.
  Без контура фигура на тёмном фоне расплывается.
* **Ограниченная палитра.** На фигуру 15–25 цветов. Плавный градиент из
  шейдера квантуется в три-четыре ступени, и это читается как рисунок.
* **Крупный пиксель.** Целое число пикселей экрана на пиксель картинки.

Всё считается по массиву пикселей, поэтому шаг не зависит от движка: тот же
код пригодится и для кадра из игры.
"""

import os
import struct
import zlib

import bpy
import numpy as np

# Цвет контура: почти чёрный, но всё же с синим уклоном. Он должен быть
# темнее фона, иначе силуэт не отделяется от арены.
OUTLINE = (0.008, 0.010, 0.020)

# Ступени яркости. Пять, а не три: на три света и тени не хватает, и
# фигура читается плоским пятном.
LEVELS = (0.50, 0.68, 0.86, 1.04, 1.22)


def load_rgba(path):
    """Пиксели как есть, без гамма-преобразования.

    `Non-Color` важен: в sRGB Blender раскодировал бы значения, и запись
    обратно сделала бы двойную гамму — цвета уехали бы в серое.
    """
    image = bpy.data.images.load(path, check_existing=False)
    image.colorspace_settings.name = "Non-Color"
    width, height = image.size
    buffer = np.empty(width * height * 4, dtype=np.float32)
    image.pixels.foreach_get(buffer)
    bpy.data.images.remove(image)
    # Ряды в Blender идут снизу вверх: переворачиваем к обычному порядку.
    return buffer.reshape(height, width, 4)[::-1].copy()


def save_rgba(array, path):
    """Запись PNG вручную, без цветового преобразования Blender.

    `image.save()` применяет к пикселям свою цветовую обработку, и значения,
    прочитанные как есть, при записи кодируются повторно: тёмный фон уезжает
    в серый, а алый плащ — в коричневый. Здесь байты пишутся ровно те, что
    посчитаны.
    """
    height, width, _ = array.shape
    pixels = np.clip(array * 255.0 + 0.5, 0, 255).astype(np.uint8)

    raw = bytearray()
    for row in range(height):
        raw.append(0)  # фильтр строки: без него PNG-декодер не разберётся
        raw.extend(pixels[row].tobytes())

    def chunk(tag, payload):
        return (struct.pack(">I", len(payload)) + tag + payload
                + struct.pack(">I", zlib.crc32(tag + payload) & 0xFFFFFFFF))

    header = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    body = (b"\x89PNG\r\n\x1a\n"
            + chunk(b"IHDR", header)
            + chunk(b"IDAT", zlib.compress(bytes(raw), 6))
            + chunk(b"IEND", b""))
    with open(path, "wb") as handle:
        handle.write(body)


def build_palette(figure_palette, extra=()):
    """Палитра из базовых цветов фигуры: по ступени на каждый оттенок.

    Считается в sRGB — в том же пространстве, в каком читаются пиксели
    готового кадра. Палитры фигур уже заданы в sRGB, поэтому переводить
    ничего не нужно: ступень — это умножение оттенка на уровень.
    """
    keys = ("cloth", "cape", "leather", "metal", "metal_dark", "gold", "skin", "accent", "iron")
    colors = []
    for key in keys:
        base = figure_palette.get(key)
        if base is None:
            continue
        for level in LEVELS:
            colors.append(tuple(min(1.0, channel * level) for channel in base))
    colors.extend(extra)
    colors.append(OUTLINE)
    return np.array(colors, dtype=np.float32)


def downscale(array, target_height):
    """Уменьшение блочным усреднением с учётом прозрачности.

    Прореживание по одному пикселю ("ближайший сосед") теряет тонкие детали:
    клинок и ремни пропадают. Усреднение сохраняет их как полутон, который
    потом всё равно квантуется в один цвет.
    """
    height, width, _ = array.shape
    step = max(1, int(round(height / target_height)))
    height = (height // step) * step
    width = (width // step) * step
    cropped = array[:height, :width]
    blocks = cropped.reshape(height // step, step, width // step, step, 4)

    alpha = blocks[..., 3:4]
    weighted = blocks[..., :3] * alpha
    total_alpha = alpha.sum(axis=(1, 3))
    color = weighted.sum(axis=(1, 3)) / np.maximum(total_alpha, 1e-5)
    out_alpha = alpha.mean(axis=(1, 3))
    return np.concatenate([color, out_alpha], axis=-1)


def crisp_alpha(array, cut=0.42):
    """Альфа в два значения: пиксель либо есть, либо нет.

    Полупрозрачная кромка после уменьшения размывает силуэт: у пиксель-арта
    граница резкая, иначе он читается как уменьшенный рендер, а не рисунок.
    Цвет краевых пикселей берётся из самого непрозрачного блока — иначе по
    контуру идёт грязная смесь с фоном.
    """
    solid = array[..., 3] >= cut
    out = array.copy()
    out[..., 3] = np.where(solid, 1.0, 0.0)
    return out


def boost_contrast(array, strength=1.10, pivot=0.42):
    """Поднять контраст до квантования.

    Рендер мягкий, и после палитры он схлопывается в один-два оттенка на
    деталь. Небольшой подъём разводит света и тени до попадания в ступени.
    """
    out = array.copy()
    rgb = out[..., :3]
    rgb = (rgb - pivot) * strength + pivot
    out[..., :3] = np.clip(rgb, 0.0, 1.0)
    return out


def quantize(array, palette):
    """Каждый пиксель — ближайший цвет палитры. Здесь и появляются ступени.

    Расстояние считается по всем трём каналам одинаково. Взвешивание под
    яркость (0.30/0.59/0.11) здесь неверно: для него синий почти не важен,
    и тёмно-синяя сталь подменялась светло-серой, а оливковый панцирь —
    жёлтым. Палитра — это набор конкретных цветов, а не оттенков серого.
    """
    height, width, _ = array.shape
    rgb = array[..., :3].reshape(-1, 3)
    diff = rgb[:, None, :] - palette[None, :, :]
    index = np.argmin((diff * diff).sum(axis=2), axis=1)
    matched = palette[index].reshape(height, width, 3)
    return np.concatenate([matched, array[..., 3:4]], axis=-1)


def add_outline(array, alpha_cut=0.5):
    """Контур вокруг силуэта: один пиксель по внешней границе.

    Обводка идёт снаружи, а не поверх фигуры. Внутри она съедала бы крайние
    пиксели доспеха, и на мелком спрайте от наплечника остаётся половина.
    """
    height, width, _ = array.shape
    # Поле в один пиксель: без него контур у края кадра обрезается.
    padded = np.zeros((height + 2, width + 2, 4), dtype=array.dtype)
    padded[1:-1, 1:-1] = array

    solid = padded[..., 3] >= alpha_cut
    empty = ~solid
    adjacent = np.zeros_like(solid)
    adjacent[1:, :] |= solid[:-1, :]
    adjacent[:-1, :] |= solid[1:, :]
    adjacent[:, 1:] |= solid[:, :-1]
    adjacent[:, :-1] |= solid[:, 1:]

    ring = empty & adjacent
    padded[ring, 0] = OUTLINE[0]
    padded[ring, 1] = OUTLINE[1]
    padded[ring, 2] = OUTLINE[2]
    padded[ring, 3] = 1.0
    return padded


def inner_lines(array, depth=0.56, threshold=0.07):
    """Тёмные линии по перепадам яркости внутри силуэта.

    Без них рука и торс одного цвета слипаются в одно пятно: контур нужен не
    только снаружи, но и между деталями. Порог низкий намеренно: между
    сталью и тёмной сталью разница небольшая, и с высоким порогом граница
    просто не находится.
    """
    height, width, _ = array.shape
    luma = array[..., 0] * 0.30 + array[..., 1] * 0.59 + array[..., 2] * 0.11
    solid = array[..., 3] >= 0.5

    dx = np.zeros_like(luma)
    dy = np.zeros_like(luma)
    dx[:, :-1] = np.abs(luma[:, 1:] - luma[:, :-1])
    dy[:-1, :] = np.abs(luma[1:, :] - luma[:-1, :])
    edge = ((dx + dy) > threshold) & solid

    out = array.copy()
    out[edge, :3] *= depth
    return out


def upscale(array, factor):
    """Крупный пиксель: каждый пиксель повторяется целым квадратом."""
    return np.repeat(np.repeat(array, factor, axis=0), factor, axis=1)


def composite(array, background):
    """Положить на фон: у рендера прозрачный фон, у картинки нужен цвет."""
    alpha = array[..., 3:4]
    rgb = array[..., :3] * alpha + np.array(background, dtype=np.float32) * (1.0 - alpha)
    out = array.copy()
    out[..., :3] = rgb
    out[..., 3] = 1.0
    return out


def pixelate(src, dst, palette, target_height=96, scale=6, background=(0.10, 0.12, 0.15)):
    """Полный проход: уменьшить, квантовать, обвести, увеличить.

    Порядок важен. Контраст поднимается до квантования: после палитры
    мягкий рендер уже схлопнулся в один оттенок, и поднимать нечего.
    """
    array = load_rgba(src)
    small = downscale(array, target_height)
    small = crisp_alpha(small)
    small = boost_contrast(small)
    small = quantize(small, palette)
    small = inner_lines(small)
    small = add_outline(small)
    small = composite(small, background)
    big = upscale(small, scale)
    save_rgba(big, dst)
    return small.shape[1], small.shape[0]


def sprite_strip(paths, dst, palette, target_height=96, margin=1, anchor_frames=None):
    """Полоса кадров для игры: прозрачный фон, без увеличения.

    Отличия от `pixelate` не косметические. Фон не запекается: спрайт ложится
    на арену, и прямоугольник своего фона он нести не должен. Кадры не
    увеличиваются: масштаб выбирает рантайм целым числом. Обрезка — по общей
    рамке всех кадров: если обрезать каждый кадр по своему силуэту, на смене
    клипа фигура прыгает по высоте и по ширине.

    Возвращает размер ячейки, номер строки подошвы и колонку привязки — по
    ним спрайт выравнивается по полу арены и по своему месту на ней.
    """
    frames = []
    for path in paths:
        small = downscale(load_rgba(path), target_height)
        small = crisp_alpha(small)
        small = boost_contrast(small)
        small = quantize(small, palette)
        small = inner_lines(small)
        small = add_outline(small)
        frames.append(small)

    solid = np.zeros(frames[0].shape[:2], dtype=bool)
    for frame in frames:
        solid |= frame[..., 3] >= 0.5
    rows = np.where(solid.any(axis=1))[0]
    cols = np.where(solid.any(axis=0))[0]
    top = max(0, rows[0] - margin)
    bottom = min(solid.shape[0] - 1, rows[-1] + margin)
    left = max(0, cols[0] - margin)
    right = min(solid.shape[1] - 1, cols[-1] + margin)

    cell_h = bottom - top + 1
    cell_w = right - left + 1
    strip = np.zeros((cell_h, cell_w * len(frames), 4), dtype=np.float32)
    for index, frame in enumerate(frames):
        strip[:, index * cell_w:(index + 1) * cell_w] = frame[top:bottom + 1, left:right + 1]

    save_rgba(strip, dst)
    # Колонка привязки — середина стоячей фигуры, а не середина ячейки:
    # лежащая фигура расширяет ячейку, и по её центру стоящий герой уехал бы
    # в сторону. Кадры для привязки задаёт генератор (стойка и удар).
    if anchor_frames is None:
        anchor_frames = range(len(frames))
    anchor_rows = np.zeros(frames[0].shape[:2], dtype=bool)
    for index in anchor_frames:
        anchor_rows |= frames[index][..., 3] >= 0.5
    anchor_cols = np.where(anchor_rows.any(axis=0))[0]
    anchor = int(round((anchor_cols[0] + anchor_cols[-1]) / 2.0)) - int(left)
    # Подошва и рост — по стоячим кадрам, а не по низу ячейки: кадр смерти
    # уводит оружие и тело ниже пола, и низ ячейки перестаёт быть полом.
    anchor_rows_y = np.where(anchor_rows.any(axis=1))[0]
    foot = int(anchor_rows_y[-1] - top)
    stand = int(anchor_rows_y[-1] - anchor_rows_y[0] + 1)
    return {"cell": [int(cell_w), int(cell_h)], "foot": foot,
            "anchor": anchor, "stand": stand}


def sheet(entries, dst, gap=12, background=(0.10, 0.12, 0.15), scale=5):
    """Полоса готовых спрайтов в один ряд — чтобы судить о стиле вместе."""
    arrays = []
    for path in entries:
        arrays.append(load_rgba(path))
    height = max(a.shape[0] for a in arrays)
    width = sum(a.shape[1] for a in arrays) + gap * (len(arrays) + 1)

    canvas = np.zeros((height + gap * 2, width, 4), dtype=np.float32)
    canvas[..., 0] = background[0]
    canvas[..., 1] = background[1]
    canvas[..., 2] = background[2]
    canvas[..., 3] = 1.0

    x = gap
    for array in arrays:
        h, w, _ = array.shape
        canvas[gap:gap + h, x:x + w, :] = array
        x += w + gap

    save_rgba(upscale(canvas, scale), dst)
    return canvas.shape[1] * scale, canvas.shape[0] * scale
