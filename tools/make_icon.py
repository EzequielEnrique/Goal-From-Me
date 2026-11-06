#!/usr/bin/env python3
"""
Dibuja el icono de Goal From Me en pixel art, estilo arcade de los 80: una pelota de cuero a la antigua (marca NASSAU) que sale disparada
sobre un atardecer retro en franjas, con estelas de velocidad y su sombra sobre el pasto.
Genera vectores de Android (cada pixel es un rectángulo), sin imágenes.

    python3 tools/make_icon.py [vista_previa.png]

Escribe en app/src/main/res/drawable/: ic_launcher_background.xml, ic_launcher_foreground.xml y
ic_launcher_monochrome.xml (para los iconos temáticos de Android 13+). Los vectores son generados: se cambian acá.
"""
import math
import os
import sys

RES = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "res")
N = 36  # grilla de 36x36 pixeles; el icono de Android mide 108dp => 3dp por pixel (la zona segura son 22x22 al centro)

# Cielo por bandas, de arriba a abajo (cada banda mide 3 pixeles): noche violeta -> magenta -> naranja -> amarillo.
SKY = ["#FF140B33", "#FF1D0F46", "#FF2A1158", "#FF3E1368", "#FF5A1473", "#FF7C1A78", "#FFA32673", "#FFCB3C66", "#FFEE5C55"]
SUN = ["#FFFFD35A", "#FFFFB547"]            # el sol: dos tonos
GRASS_A, GRASS_B = "#FF1E7A3A", "#FF176330"  # pasto a franjas
INK = "#FF0B0618"
# La pelota: cuero marrón de las de antes, costuras oscuras y la marca estampada en crema.
LEATHER, LEATHER_LIGHT, LEATHER_SHADE = "#FFB5652A", "#FFD08A45", "#FF8A4A1C"
SEAM, PRINT = "#FF4E2209", "#FFFFF1B8"
WHITE = "#FFFFFFFF"
LIME = "#FFD9F24A"
STAR = "#FFFFF1B8"

CX, CY, R = 18.0, 16.0, 9.6  # la pelota
GROUND = 28                    # fila donde empieza el pasto


# Letras de 3x5 (la N lleva 4 de ancho para que se lea): la marca va en dos renglones, NAS / SAU.
FONT = {
    "N": ["X..X", "XX.X", "X.XX", "X..X", "X..X"],
    "A": [".X.", "X.X", "XXX", "X.X", "X.X"],
    "S": ["XXX", "X..", "XXX", "..X", "XXX"],
    "U": ["X.X", "X.X", "X.X", "X.X", "XXX"],
}
BRAND = ["NAS", "SAU"]


def brand_pixels():
    """Pixeles (x, y) de la marca, centrada en la pelota."""
    lines = []
    for word in BRAND:
        cols = [FONT[ch] for ch in word]
        w = sum(len(g[0]) for g in cols) + (len(cols) - 1)
        lines.append((cols, w))
    total_h = 5 * len(lines) + (len(lines) - 1)
    y0 = int(round(CY - total_h / 2.0))
    out = set()
    for li, (cols, w) in enumerate(lines):
        x = int(round(CX - w / 2.0))
        y = y0 + li * 6
        for g in cols:
            for r, row in enumerate(g):
                for c, ch in enumerate(row):
                    if ch == "X":
                        out.add((x + c, y + r))
            x += len(g[0]) + 1
    return out


def ball():
    """Devuelve {(x, y): color} de la pelota: contorno de tinta, cuero con luz arriba a la izquierda, costuras y marca."""
    px = {}
    brand = brand_pixels()
    bx = [x for x, _ in brand]
    by = [y for _, y in brand]
    for y in range(N):
        for x in range(N):
            dx, dy = x + .5 - CX, y + .5 - CY
            d = math.hypot(dx, dy)
            if d > R:
                continue
            col = LEATHER
            if dx + dy > 5.0 and d > R - 3.6:
                col = LEATHER_SHADE
            elif dx + dy < -6.0 and d > R - 4.2:
                col = LEATHER_LIGHT
            # costuras: dos meridianos con puntadas (un pixel sí, uno no), lejos de la marca
            span = math.sqrt(max(0.0, 1 - (dy / R) ** 2))
            for sgn in (-1, 1):
                if abs(dx - sgn * .80 * R * span) < .55 and (x + y) % 2 == 0:
                    col = SEAM
            if d > R - 1.15:
                col = INK
            px[(x, y)] = col
    for xy in brand:
        if xy in px and px[xy] != INK:
            px[xy] = PRINT
    return px


def sprite_grid():
    """Foreground: pelota, estelas, destellos y sombra, en una grilla N x N de colores (o None)."""
    g = [[None] * N for _ in range(N)]
    # Sombra elíptica sobre el pasto, en el piso.
    for y in range(GROUND, N):
        for x in range(N):
            if ((x + .5 - CX) / 7.0) ** 2 + ((y + .5 - (GROUND + 2.6)) / 1.7) ** 2 <= 1:
                g[y][x] = "#8C000000"
    # Estelas de velocidad hacia la izquierda y arriba (la pelota viene de abajo a la izquierda).
    for (y, x0, x1, c) in [(13, 3, 7, LIME), (16, 1, 7, LIME), (19, 4, 8, LIME), (22, 8, 10, LIME)]:
        for x in range(x0, x1 + 1):
            g[y][x] = c
    # Pelota (con una sombra dura de un pixel abajo a la derecha para que se despegue del cielo).
    b = ball()
    for (x, y) in b:
        if x + 1 < N and y + 1 < N and (x + 1, y + 1) not in b and g[y + 1][x + 1] is None:
            g[y + 1][x + 1] = "#66000000"
    for (x, y), c in b.items():
        g[y][x] = c
    # Destellos (cruces de un pixel) y estrellitas.
    for (sx, sy) in [(28, 6), (7, 8)]:
        for dx, dy in [(0, 0), (1, 0), (-1, 0), (0, 1), (0, -1)]:
            g[sy + dy][sx + dx] = STAR if (dx, dy) != (0, 0) else "#FFFFFFFF"
    g[11][30] = STAR
    g[24][5] = STAR
    return g


def background_grid():
    g = [[None] * N for _ in range(N)]
    for y in range(N):
        band = min(y // 3, len(SKY) - 1)
        for x in range(N):
            g[y][x] = SKY[band]
    # Sol retro: disco con las franjas que lo van cortando hacia abajo, detrás de la pelota.
    scx, scy, sr = 18, 19, 14.5
    for y in range(N):
        for x in range(N):
            if math.hypot(x + .5 - scx, y + .5 - scy) <= sr and y < GROUND:
                cut = y - 21
                if cut >= 0 and (cut % 3) == 2:   # cortes del sol
                    continue
                g[y][x] = SUN[0] if y < 19 else SUN[1]
    # Pasto a franjas verticales.
    for y in range(GROUND, N):
        for x in range(N):
            g[y][x] = GRASS_A if (x // 4) % 2 == 0 else GRASS_B
    for x in range(N):
        g[GROUND][x] = "#FF35A04E"   # borde iluminado del césped
    # Estrellas fijas en el cielo.
    for (x, y) in [(3, 2), (11, 4), (22, 1), (31, 3), (26, 9), (5, 14)]:
        g[y][x] = "#FFE9DEFF"
    return g


def runs_by_color(grid):
    out = {}
    for y, row in enumerate(grid):
        x = 0
        while x < len(row):
            c = row[x]
            if c is None:
                x += 1
                continue
            x2 = x
            while x2 + 1 < len(row) and row[x2 + 1] == c:
                x2 += 1
            out.setdefault(c, []).append((x, y, x2 - x + 1))
            x = x2 + 1
    return out


def path_xml(color, runs):
    d = " ".join(f"M{x},{y}h{w}v1h-{w}z" for x, y, w in runs)
    return f'    <path android:fillColor="{color}" android:pathData="{d}" />'


def vector(paths):
    return (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<!-- Generado por tools/make_icon.py: no editar a mano. -->\n'
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
        '    android:width="108dp" android:height="108dp"\n'
        f'    android:viewportWidth="{N}" android:viewportHeight="{N}">\n'
        + "\n".join(paths) + "\n</vector>\n"
    )


def from_grid(grid):
    return vector([path_xml(c, r) for c, r in runs_by_color(grid).items()])


def monochrome():
    """Silueta de un solo color: la pelota con sus parches calados y las estelas."""
    m = [[None] * N for _ in range(N)]
    b = ball()
    for (x, y), c in b.items():
        if c in (INK, SEAM, PRINT):
            m[y][x] = "#FF000000"
    # Las estelas y la sombra del piso hacen de base.
    for (y, x0, x1) in [(13, 3, 7), (16, 1, 7), (19, 4, 8), (22, 8, 10)]:
        for x in range(x0, x1 + 1):
            m[y][x] = "#FF000000"
    for x in range(10, 26):
        m[GROUND + 2][x] = "#FF000000"
    return from_grid(m)


def preview(path):
    from PIL import Image
    bg, fg = background_grid(), sprite_grid()
    scale = 16
    img = Image.new("RGBA", (N * scale, N * scale))
    def rgba(h):
        v = [int(h[i:i + 2], 16) for i in (1, 3, 5, 7)]
        return (v[1], v[2], v[3], v[0])
    for y in range(N):
        for x in range(N):
            c = rgba(bg[y][x])
            f = fg[y][x]
            if f:
                fr = rgba(f)
                a = fr[3] / 255
                c = tuple(int(c[i] * (1 - a) + fr[i] * a) for i in range(3)) + (255,)
            for dy in range(scale):
                for dx in range(scale):
                    img.putpixel((x * scale + dx, y * scale + dy), c)
    img.save(path)


def main():
    d = os.path.join(RES, "drawable")
    open(os.path.join(d, "ic_launcher_background.xml"), "w").write(from_grid(background_grid()))
    open(os.path.join(d, "ic_launcher_foreground.xml"), "w").write(from_grid(sprite_grid()))
    open(os.path.join(d, "ic_launcher_monochrome.xml"), "w").write(monochrome())
    print("icono escrito en", os.path.normpath(d))
    if len(sys.argv) > 1:
        preview(sys.argv[1])
        print("vista previa:", sys.argv[1])


if __name__ == "__main__":
    main()
