#!/usr/bin/env python3
"""
Dibuja el icono de Goal From Me en pixel art: una figurita de álbum (jugador pateando de volea, número 9)
sobre una cancha a franjas. Genera vectores de Android (cada pixel es un rectángulo), sin imágenes.

    python3 tools/make_icon.py [vista_previa.png]

Escribe en app/src/main/res/drawable/: ic_launcher_background.xml, ic_launcher_foreground.xml y
ic_launcher_monochrome.xml (para los iconos temáticos de Android 13+). Los dibujos se editan acá, en los ASCII.
"""
import os
import sys

RES = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "res")
N = 36  # grilla de 36x36 pixeles; el icono de Android mide 108dp => 3dp por pixel (la zona segura son 22x22 al centro)

PAL = {
    "K": "#FF05100E",  # tinta
    "L": "#FFD9F24A",  # lima
    "D": "#FF8CA02C",  # lima oscuro
    "A": "#FFFFC030",  # ámbar
    "W": "#FFFFFFFF",
    "S": "#FFE7B58F",  # piel
    "H": "#FF3A2418",  # pelo
    "R": "#FFE0463C",  # botín
    "N": "#FF14325C",  # cielo de noche
    "n": "#FF1E4C86",  # cielo, franja clara
    "G": "#FF2E9448",  # pasto
    "g": "#FF29873F",
    "y": "#FFF6F1A8",  # estrella
    "B": "#FFFFE9A6",  # ámbar claro (pista de las barras)
}

# Cancha de fondo: franjas anchas, dos verdes oscuros.
BG_DARK, BG_LIGHT = "#FF0C2A1C", "#FF11391F"

# La ventana de la figurita (12 de ancho x 13 de alto): cielo de noche, un jugador pateando de volea y el pasto.
WINDOW = [
    "NNNNNNNNNNyN",
    "NNNNNNNNNNNN",
    "NyNHHNNNNNNN",
    "NNHSSNNNNNNN",
    "NNNSSNNNNNNN",
    "NSLLLSNNNWKN",
    "NNLLLNNSRWWN",
    "NNLLLNSNNNNN",
    "NNWWWWNNNNNN",
    "NNNSNNNNNNNN",
    "NNRRNNNNNNNN",
    "GgGgGgGgGgGg",
    "gGgGgGgGgGgG",
]


def card():
    """La figurita entera: 18 x 22 pixeles. Marco de tinta, borde lima, ventana y, abajo, dos barras de estadísticas."""
    k, l = "K", "L"
    rows = [k * 18, k + l * 16 + k, k + l + k * 14 + l + k]
    rows += [k + l + k + w + k + l + k for w in WINDOW]
    rows += [k + l + k * 14 + l + k]
    gap = k + l + "A" * 14 + l + k
    bar = lambda fill: k + l + "A" + "K" * fill + "B" * (12 - fill) + "A" + l + k
    rows += [bar(9), gap, bar(6)]
    rows += [k + l * 16 + k, k * 18]
    # Esquinas redondeadas de un pixel, como una figurita de verdad.
    rows[0] = "." + rows[0][1:-1] + "."
    rows[-1] = "." + rows[-1][1:-1] + "."
    assert len(rows) == 22 and all(len(r) == 18 for r in rows), [len(r) for r in rows]
    return rows


def blank(w, h, ch="."):
    return [[ch] * w for _ in range(h)]


def build():
    cx, cy = 9, 7  # esquina de la figurita (centrada: 18x22 en 36x36)
    art = blank(N, N)
    for y, row in enumerate(card()):
        for x, ch in enumerate(row):
            art[cy + y][cx + x] = ch
    # Sombra de la figurita (un pixel abajo y a la derecha) para que se despegue de la cancha.
    shadow = blank(N, N)
    for y in range(N):
        for x in range(N):
            if art[y][x] != "." and y + 1 < N and x + 1 < N and art[y + 1][x + 1] == ".":
                shadow[y + 1][x + 1] = "s"
    return art, shadow


def rects(grid, only=None):
    """Junta pixeles contiguos de un mismo color en tiras horizontales."""
    out = {}
    for y, row in enumerate(grid):
        x = 0
        while x < len(row):
            ch = row[x]
            if ch == "." or (only and ch not in only):
                x += 1
                continue
            x2 = x
            while x2 + 1 < len(row) and row[x2 + 1] == ch:
                x2 += 1
            out.setdefault(ch, []).append((x, y, x2 - x + 1))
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


def background():
    paths = [f'    <path android:fillColor="{BG_DARK}" android:pathData="M0,0h{N}v{N}h-{N}z" />']
    runs = [(0, y, N) for y in range(0, N, 6) if (y // 6) % 2 == 1]
    paths.append(path_xml(BG_LIGHT, runs))
    # Línea de medio campo y círculo central, bien tenues y a pixel.
    line = "#FF1B5A2E"
    ring = []
    cxr, cyr, r = N / 2 - .5, N / 2 - .5, 12
    pts = set()
    for a in range(0, 360, 3):
        import math
        pts.add((round(cxr + r * math.cos(math.radians(a))), round(cyr + r * math.sin(math.radians(a)))))
    ring = [(x, y, 1) for x, y in sorted(pts, key=lambda p: (p[1], p[0])) if 0 <= x < N and 0 <= y < N]
    paths.append(path_xml(line, ring))
    return vector(paths)


def foreground(art, shadow):
    paths = []
    sh = rects(shadow)
    if "s" in sh:
        paths.append(path_xml("#66000000", sh["s"]))
    for ch, runs in rects(art).items():
        paths.append(path_xml(PAL[ch], runs))
    return vector(paths)


def monochrome(art):
    """Silueta de un solo color: marco, banda inferior, jugador y pelota. Las ventanas quedan vacías."""
    m = blank(N, N)
    for y in range(N):
        for x in range(N):
            ch = art[y][x]
            if ch in "KLAHSRWB":
                m[y][x] = "M"
    # La ventana del cielo queda vacía, salvo el jugador y la pelota.
    keep = set("HSRLWA")
    for y in range(N):
        for x in range(N):
            if art[y][x] in "NnGgy":
                m[y][x] = "."
    runs = rects(m)
    return vector([path_xml("#FF000000", runs["M"])])


def preview(path):
    from PIL import Image
    art, shadow = build()
    scale = 16
    img = Image.new("RGB", (N * scale, N * scale))
    bg = Image.new("RGB", (N, N))
    for y in range(N):
        for x in range(N):
            bg.putpixel((x, y), tuple(int(BG_LIGHT[i:i + 2], 16) for i in (3, 5, 7)) if (y // 6) % 2 == 1
                        else tuple(int(BG_DARK[i:i + 2], 16) for i in (3, 5, 7)))
    for y in range(N):
        for x in range(N):
            c = bg.getpixel((x, y))
            if shadow[y][x] == "s":
                c = tuple(int(v * .6) for v in c)
            ch = art[y][x]
            if ch != ".":
                h = PAL[ch]
                c = tuple(int(h[i:i + 2], 16) for i in (3, 5, 7))
            for dy in range(scale):
                for dx in range(scale):
                    img.putpixel((x * scale + dx, y * scale + dy), c)
    img.save(path)


def main():
    art, shadow = build()
    d = os.path.join(RES, "drawable")
    open(os.path.join(d, "ic_launcher_background.xml"), "w").write(background())
    open(os.path.join(d, "ic_launcher_foreground.xml"), "w").write(foreground(art, shadow))
    open(os.path.join(d, "ic_launcher_monochrome.xml"), "w").write(monochrome(art))
    print("icono escrito en", os.path.normpath(d))
    if len(sys.argv) > 1:
        preview(sys.argv[1])
        print("vista previa:", sys.argv[1])


if __name__ == "__main__":
    main()
