import math
from pathlib import Path

from PIL import Image

SIZE = 32
SCALE = 16
BORDER_TOP = "#454b59"
BORDER_BOTTOM = "#30343d"
SHELF = "#3a3f4b"
BACKGROUND_ROWS = [
    "#292d37", "#292d37", "#292c36", "#282c35", "#272b34", "#262a33", "#262932", "#252931",
    "#242831", "#242730", "#23262f", "#22252e", "#21252d", "#21242c", "#20232b", "#1f222a",
    "#1f2229", "#1e2128", "#1d2027", "#1d1f26", "#1c1f25", "#1b1e24", "#1a1d23", "#1a1c22",
    "#191b22", "#181b21", "#181a20", "#17191f", "#16181e", "#15181d", "#15171c", "#15171c",
]

RING_LIGHT = "#aaffff"
RING = "#55ffff"
RING_DARK = "#2a8f99"
GLASS = "#10262e"
GRASS_LIGHT = "#8dff8d"
GRASS = "#55ff55"
GRASS_DARK = "#2a9a3a"
DIRT_LIGHT = "#b07a4a"
DIRT = "#8a5a33"
DIRT_DARK = "#5e3b20"
HANDLE_LIGHT = "#ffd666"
HANDLE = "#ffaa00"
HANDLE_DARK = "#c27c00"

LENS_CENTER = (13.5, 12.5)
LENS_RADIUS = 8.2


def frame() -> dict[tuple[int, int], str]:
    cells = {}
    for y in range(SIZE):
        border = BORDER_TOP if y < SIZE // 2 else BORDER_BOTTOM
        inset = 2 if y in (0, SIZE - 1) else 1 if y in (1, SIZE - 2) else 0
        for x in range(inset, SIZE - inset):
            edge = y in (0, SIZE - 1) or x in (inset, SIZE - 1 - inset)
            cells[(x, y)] = border if edge else BACKGROUND_ROWS[y]
    for x in range(4, 28):
        cells[(x, 26)] = SHELF
    return cells


def handle() -> dict[tuple[int, int], str]:
    cells = {}
    for step in range(7):
        x, y = 19 + step, 18 + step
        cells[(x, y)] = HANDLE_LIGHT
        cells[(x + 1, y)] = HANDLE
        cells[(x, y + 1)] = HANDLE_DARK
        cells[(x + 1, y + 1)] = HANDLE_DARK
    return cells


def lens() -> dict[tuple[int, int], str]:
    cells = {}
    cx, cy = LENS_CENTER
    for x in range(SIZE):
        for y in range(SIZE):
            distance = math.hypot(x + 0.5 - cx, y + 0.5 - cy)
            if abs(distance - LENS_RADIUS) < 0.55:
                cells[(x, y)] = RING_LIGHT if x + y + 1 < cx + cy - 4 else RING_DARK if x + y + 1 > cx + cy + 4 else RING
            elif abs(distance - (LENS_RADIUS - 1)) < 0.5:
                cells[(x, y)] = RING_DARK
            elif distance < LENS_RADIUS - 1.5:
                cells[(x, y)] = GLASS
    return cells


def block() -> dict[tuple[int, int], str]:
    cells = {}
    left, top = 10, 9
    for dx in range(7):
        for dy in range(7):
            x, y = left + dx, top + dy
            if dy < 2:
                color = GRASS_LIGHT if dx < 2 else GRASS_DARK if dx > 4 else GRASS
            elif dy == 2 and dx % 3 == 1:
                color = GRASS_DARK
            else:
                color = DIRT_LIGHT if dx < 2 else DIRT_DARK if dx > 4 else DIRT
            cells[(x, y)] = color
    return cells


def compose() -> dict[tuple[int, int], str]:
    motif = {}
    motif.update(handle())
    motif.update(lens())
    layers = frame()
    layers.update(motif)
    layers.update(block())
    return {cell: color for cell, color in layers.items() if 0 <= cell[0] < SIZE and 0 <= cell[1] < SIZE}


def write_svg(cells: dict[tuple[int, int], str], path: Path) -> None:
    rects = "".join(
        f'<rect x="{x}" y="{y}" width="1" height="1" fill="{color}"/>'
        for (x, y), color in sorted(cells.items(), key=lambda item: (item[0][1], item[0][0]))
    )
    path.write_text(
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {SIZE} {SIZE}" width="512" height="512" '
        f'shape-rendering="crispEdges">{rects}</svg>',
        encoding="utf-8",
    )


def write_png(cells: dict[tuple[int, int], str], path: Path) -> None:
    image = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    for (x, y), color in cells.items():
        image.putpixel((x, y), tuple(int(color[i:i + 2], 16) for i in (1, 3, 5)) + (255,))
    image.resize((SIZE * SCALE, SIZE * SCALE), Image.NEAREST).save(path)


def main() -> None:
    target = Path(__file__).resolve().parent.parent
    cells = compose()
    write_svg(cells, target / "icon.svg")
    write_png(cells, target / "icon.png")


if __name__ == "__main__":
    main()
