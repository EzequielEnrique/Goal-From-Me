#!/usr/bin/env python3
"""
Genera todos los sonidos de Goal From Me desde cero (nada de samples de terceros).

    python3 tools/make_sounds.py

Escribe WAVs mono de 22,05 kHz en app/src/main/res/raw/. La música del menú es una composición propia
(La menor, 120 bpm, 16 compases) que se repite sin cortes; el resto son efectos sintetizados:
clic, pase, remate, palo, atajada, silbatos, hinchada, gol, suspiro y ambiente de estadio.
"""
import os
import wave

import numpy as np

SR = 22050
OUT = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "res", "raw")
rng = np.random.default_rng(1986)


def t_axis(dur):
    return np.arange(int(SR * dur)) / SR


def env_ar(n, attack, release):
    """Envolvente lineal: sube en `attack` segundos y cae en `release`."""
    e = np.ones(n)
    a = max(1, int(attack * SR))
    r = max(1, int(release * SR))
    e[:a] = np.linspace(0, 1, a)
    e[-r:] = np.minimum(e[-r:], np.linspace(1, 0, r))
    return e


def noise(dur):
    return rng.standard_normal(int(SR * dur))


def fft_filter(x, lo=None, hi=None, order=2):
    """Pasa-banda por FFT (circular: sirve para loops sin costura)."""
    n = len(x)
    f = np.fft.rfftfreq(n, 1 / SR)
    g = np.ones_like(f)
    if lo:
        g *= 1 / (1 + (lo / np.maximum(f, 1e-3)) ** (2 * order))
    if hi:
        g *= 1 / (1 + (f / hi) ** (2 * order))
    return np.fft.irfft(np.fft.rfft(x) * g, n)


def norm(x, peak=.9):
    m = np.max(np.abs(x))
    return x / m * peak if m > 0 else x


def save(name, x):
    x = np.tanh(np.asarray(x) * 1.0) if np.max(np.abs(x)) > 1 else np.asarray(x)
    pcm = (np.clip(x, -1, 1) * 32767).astype("<i2")
    os.makedirs(OUT, exist_ok=True)
    path = os.path.join(OUT, name + ".wav")
    with wave.open(path, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(pcm.tobytes())
    print(f"{name:18s} {len(x) / SR:5.1f} s  {os.path.getsize(path) / 1024:6.0f} KB")


# ------------------------------------------------------------------ efectos

def click():
    t = t_axis(.09)
    f = 760 + 700 * np.minimum(t / .03, 1)
    x = np.sign(np.sin(2 * np.pi * np.cumsum(f) / SR)) * .35 * np.exp(-t * 55)
    x += fft_filter(noise(.09), lo=2000) * .12 * np.exp(-t * 120)
    return norm(x * env_ar(len(t), .002, .02), .7)


def thump(dur, f0, f1, decay):
    t = t_axis(dur)
    f = f1 + (f0 - f1) * np.exp(-t * 38)
    return np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t * decay)


def pass_kick():
    t = t_axis(.22)
    x = thump(.22, 190, 80, 22) * .9
    x += fft_filter(noise(.22), lo=900, hi=4500) * np.exp(-t * 60) * .55
    return norm(x * env_ar(len(t), .002, .05), .8)


def shot_kick():
    t = t_axis(.55)
    x = thump(.55, 150, 45, 12) * 1.0
    x += fft_filter(noise(.55), lo=700, hi=6500) * np.exp(-t * 38) * .9
    # El soplido de la pelota al irse.
    sw = fft_filter(noise(.55), lo=600, hi=2400) * np.sin(np.pi * np.minimum(t / .5, 1)) ** 2 * .22
    return norm((x + sw) * env_ar(len(t), .001, .08), .95)


def post_hit():
    t = t_axis(1.1)
    x = np.zeros_like(t)
    for f, a, d in [(430, 1, 5.5), (1120, .7, 7), (1890, .5, 9), (2970, .35, 12), (4310, .2, 16)]:
        x += a * np.sin(2 * np.pi * f * t) * np.exp(-t * d)
    x += fft_filter(noise(1.1), lo=1500) * np.exp(-t * 90) * .6
    return norm(x * env_ar(len(t), .001, .1), .85)


def save_glove():
    t = t_axis(.4)
    x = thump(.4, 130, 60, 26) * .8
    x += fft_filter(noise(.4), lo=300, hi=2600) * np.exp(-t * 48) * 1.0
    return norm(x * env_ar(len(t), .001, .06), .85)


def whistle_burst(dur, f=2850, trill=34):
    """Silbato de bolita: dos tonos muy cerca que baten + soplido."""
    t = t_axis(dur)
    vib = 1 + .006 * np.sin(2 * np.pi * 5.5 * t)
    a = np.sin(2 * np.pi * np.cumsum(f * vib) / SR)
    b = np.sin(2 * np.pi * np.cumsum((f + trill) * vib) / SR)
    pea = .65 + .35 * np.sign(np.sin(2 * np.pi * trill * t))
    tone = (a + b) * .5 * pea
    tone += .25 * np.sin(2 * np.pi * np.cumsum(f * 2 * vib) / SR)
    breath = fft_filter(noise(dur), lo=2200, hi=5200) * .35
    return (tone + breath) * env_ar(len(t), .012, .05)


def silence(dur):
    return np.zeros(int(SR * dur))


def whistle_short():
    return norm(whistle_burst(.55), .8)


def whistle_end():
    # Tres pitazos: dos cortos y uno largo, como el final del partido.
    x = np.concatenate([
        whistle_burst(.32), silence(.12),
        whistle_burst(.32, f=2900), silence(.12),
        whistle_burst(1.1, f=2800),
    ])
    return norm(x, .8)


def crowd_bed(dur, lo=250, hi=2600):
    x = fft_filter(noise(dur), lo=lo, hi=hi, order=2)
    # Un murmullo de fondo: la mezcla de muchas voces se mueve despacio.
    return x / np.max(np.abs(x))


def goal_roar():
    dur = 4.6
    t = t_axis(dur)
    roar = crowd_bed(dur, 220, 3200)
    swell = np.minimum(t / .35, 1) ** .7 * np.exp(-np.maximum(t - 1.6, 0) * .75)
    flutter = 1 + .18 * np.sin(2 * np.pi * 3.1 * t) + .1 * np.sin(2 * np.pi * 7.3 * t + 1)
    x = roar * swell * flutter * .85
    # Bocina de cancha: acorde que se sostiene un instante.
    horn = np.zeros_like(t)
    for f in (233.1, 311.1, 349.2):
        for k in (1, 2, 3, 4):
            horn += np.sin(2 * np.pi * f * k * t + k) / k
    horn *= env_ar(len(t), .02, .1) * (t < .9) * .12
    # Redoblante de festejo.
    drum = np.zeros_like(t)
    for i in range(10):
        s = int((.15 + i * .09) * SR)
        n = min(int(.07 * SR), len(t) - s)
        drum[s:s + n] += fft_filter(noise(.07), lo=500, hi=5000)[:n] * np.exp(-np.arange(n) / SR * 55) * (.2 + i * .02)
    return norm(x + horn + drum, .95) * env_ar(len(t), .004, .9)


def chance_ooh():
    dur = 1.7
    t = t_axis(dur)
    sweep = 330 + 520 * (t / dur) ** 1.4
    base = noise(dur)
    n = len(t)
    spec = np.fft.rfft(base)
    f = np.fft.rfftfreq(n, 1 / SR)
    # Formante que sube: la gente hace "ooooh".
    out = np.zeros(n)
    for seg in range(20):
        a, b = int(n * seg / 20), int(n * (seg + 1) / 20)
        c = sweep[(a + b) // 2]
        g = np.exp(-((f - c) / (c * .35)) ** 2) + .4 * np.exp(-((f - c * 2.6) / (c * .6)) ** 2)
        y = np.fft.irfft(spec * g, n)
        out[a:b] = y[a:b]
    swell = np.sin(np.pi * np.minimum(t / dur, 1)) ** 1.5
    return norm(out * swell, .75)


def groan():
    dur = 1.7
    t = t_axis(dur)
    sweep = 760 - 420 * (t / dur) ** .8
    base = noise(dur)
    n = len(t)
    spec = np.fft.rfft(base)
    f = np.fft.rfftfreq(n, 1 / SR)
    out = np.zeros(n)
    for seg in range(20):
        a, b = int(n * seg / 20), int(n * (seg + 1) / 20)
        c = sweep[(a + b) // 2]
        g = np.exp(-((f - c) / (c * .4)) ** 2) + .3 * np.exp(-((f - c * 2.2) / (c * .6)) ** 2)
        out[a:b] = np.fft.irfft(spec * g, n)[a:b]
    swell = np.minimum(t / .2, 1) * np.exp(-np.maximum(t - .5, 0) * 1.6)
    return norm(out * swell, .7)


def stadium_loop():
    dur = 12.0
    t = t_axis(dur)
    x = crowd_bed(dur, 160, 2200)
    # Oleadas de gente: ciclos enteros para que el loop no tenga costura.
    swell = .55 + .25 * np.sin(2 * np.pi * (1 / dur) * 1 * t) + .12 * np.sin(2 * np.pi * (3 / dur) * t + 1.3)
    x = x * swell
    # Aplausos sueltos.
    for _ in range(26):
        s = int(rng.uniform(0, dur - .2) * SR)
        n = int(.05 * SR)
        clap = fft_filter(noise(.05), lo=1200, hi=5000) * np.exp(-np.arange(n) / SR * 90) * rng.uniform(.04, .12)
        x[s:s + n] += clap[:len(x[s:s + n])]
    return norm(x, .5)


# ------------------------------------------------------------------ música del menú

BPM = 120
BEAT = 60 / BPM
BARS = 16


def midi(m):
    return 440 * 2 ** ((m - 69) / 12)


def synth_note(freq, dur, kind, vol=1.0):
    n = int(dur * SR)
    t = np.arange(n) / SR
    if kind == "pulse":      # lead tipo 8 bits
        duty = .35 + .1 * np.sin(2 * np.pi * 4 * t)
        ph = (freq * t) % 1
        x = np.where(ph < duty, 1.0, -1.0) * .5
        x = fft_filter(x, hi=5200) if n > 64 else x
        e = env_ar(n, .008, min(.07, dur / 2))
    elif kind == "brass":    # metales con ataque que se abre
        x = np.zeros(n)
        bright = np.minimum(t / .06, 1)
        for k in range(1, 9):
            x += np.sin(2 * np.pi * freq * k * t) / k * (bright ** (k * .35))
        x *= 1 + .03 * np.sin(2 * np.pi * 5.3 * t)
        e = env_ar(n, .025, min(.09, dur / 2))
    elif kind == "bass":
        ph = (freq * t) % 1
        x = (2 * ph - 1) * .6 + np.sin(2 * np.pi * freq * t) * .6
        x = fft_filter(x, hi=420)
        e = env_ar(n, .006, min(.05, dur / 2)) * np.exp(-t * 1.6)
    else:                    # pad: triángulo suave
        ph = (freq * t) % 1
        x = (2 * np.abs(2 * ph - 1) - 1) * .5
        e = env_ar(n, .05, min(.15, dur / 2))
    return x * e * vol


def place(buf, start_s, sig):
    s = int(start_s * SR)
    n = min(len(sig), len(buf) - s)
    if n > 0:
        buf[s:s + n] += sig[:n]


def kick_drum():
    return thump(.28, 140, 48, 15) * .95


def snare():
    n = int(.2 * SR)
    t = np.arange(n) / SR
    return (fft_filter(noise(.2), lo=1200, hi=7000) * np.exp(-t * 28) * .7 + np.sin(2 * np.pi * 190 * t) * np.exp(-t * 30) * .4)


def hat(open_=False):
    d = .16 if open_ else .05
    n = int(d * SR)
    return fft_filter(noise(d), lo=5000) * np.exp(-np.arange(n) / SR * (22 if open_ else 80)) * .25


def clap():
    n = int(.22 * SR)
    t = np.arange(n) / SR
    x = np.zeros(n)
    for o in (0, .012, .026):
        s = int(o * SR)
        x[s:] += fft_filter(noise(.22), lo=900, hi=4200)[:n - s] * np.exp(-(t[:n - s]) * 38)
    return x * .55


# Raíces de los acordes (Am F C G) y sus notas.
CHORDS = {
    "Am": (45, [57, 60, 64]),
    "F": (41, [53, 57, 60]),
    "C": (48, [55, 60, 64]),
    "G": (43, [55, 59, 62]),
    "E": (40, [52, 56, 59]),
}
PROG = ["Am", "F", "C", "G", "Am", "F", "G", "E", "Am", "F", "C", "G", "Am", "F", "G", "E"]

# Melodía por compás: (paso de corchea 0..7, nota midi, duración en corcheas).
A1 = [
    [(0, 76, 2), (2, 76, 1), (3, 74, 1), (4, 72, 3), (7, 69, 1)],
    [(0, 77, 2), (2, 77, 1), (3, 76, 1), (4, 74, 3), (7, 72, 1)],
    [(0, 76, 2), (2, 79, 1), (3, 76, 1), (4, 72, 2), (6, 74, 2)],
    [(0, 74, 4), (4, 71, 2), (6, 74, 2)],
]
B1 = [
    [(0, 81, 2), (2, 79, 1), (3, 76, 1), (4, 77, 2), (6, 76, 2)],
    [(0, 77, 2), (2, 76, 1), (3, 74, 1), (4, 72, 2), (6, 74, 2)],
    [(0, 74, 1), (1, 76, 1), (2, 77, 2), (4, 79, 2), (6, 76, 2)],
    [(0, 80, 2), (2, 76, 1), (3, 80, 1), (4, 83, 3), (7, 81, 1)],
]
# Cierre: sube y vuelve a empezar.
B2 = [
    B1[0],
    B1[1],
    [(0, 74, 1), (1, 76, 1), (2, 77, 1), (3, 79, 1), (4, 81, 2), (6, 83, 2)],
    [(0, 80, 4), (4, 76, 2), (6, 80, 1), (7, 82, 1)],
]


def music_menu():
    total = BARS * 4 * BEAT
    tail = 2.0
    buf = np.zeros(int((total + tail) * SR))
    for bar in range(BARS):
        t0 = bar * 4 * BEAT
        root, tones = CHORDS[PROG[bar]]
        sect = bar // 4          # 0 intro-A, 1 B, 2 A fuerte, 3 B cierre
        ease = bar >= BARS - 2   # los dos últimos compases aflojan para volver al comienzo sin salto
        # Bajo: raíz, raíz, octava, raíz...
        for step, (off, oct_) in enumerate([(0, 0), (1, 0), (2, 12), (3, 0), (4, 0), (5, 0), (6, 12), (7, 7)]):
            place(buf, t0 + step * BEAT / 2, synth_note(midi(root + oct_), BEAT / 2 * .9, "bass", .55))
        # Acordes sostenidos.
        for m in tones:
            place(buf, t0, synth_note(midi(m), 4 * BEAT * .98, "pad", .12))
        # Batería: bombo al tiempo, caja y palmas en 2 y 4, hi-hat en corcheas.
        for b in range(4):
            tb = t0 + b * BEAT
            if sect >= 1 or bar % 2 == 1 or b % 2 == 0:
                place(buf, tb, kick_drum() * (.9 if sect else .7) * (.75 if ease else 1))
            if b % 2 == 1 and sect >= 0:
                place(buf, tb, snare() * (.6 if sect < 2 else .8) * (.6 if ease else 1))
                if sect >= 1 and not ease:
                    place(buf, tb, clap() * .6)
            place(buf, tb, hat() * (.5 if sect == 0 or ease else .9))
            place(buf, tb + BEAT / 2, hat(open_=(b == 3)) * (.5 if ease else .8))
        # Redoble de entrada al final de cada frase (el último compás no: la música se deja caer al comienzo).
        if bar % 4 == 3 and bar != BARS - 1:
            for i in range(4):
                place(buf, t0 + 3 * BEAT + i * BEAT / 4, snare() * (.25 + .15 * i))
        # Melodía.
        phrase = [A1, B1, A1, B2][sect][bar % 4]
        kind = "pulse" if sect == 0 else "brass"
        for step, m, ln in phrase:
            ts = t0 + step * BEAT / 2
            place(buf, ts, synth_note(midi(m), ln * BEAT / 2 * .95, kind, .42 if kind == "pulse" else .36))
            if sect >= 2 and not ease:   # a partir de la 3ª frase la melodía sube con una octava abajo
                place(buf, ts, synth_note(midi(m - 12), ln * BEAT / 2 * .95, "brass", .18))
    # Loop sin costura: lo que suena después del último compás (la cola) se suma al comienzo.
    n = int(total * SR)
    body = buf[:n].copy()
    wrap = buf[n:]
    body[:len(wrap)] += wrap
    # Murmullo de tribuna debajo de todo (filtro circular: empalma solo).
    body += crowd_bed(total, 200, 1800) * .05
    # Eco de sala circular: la música del final "resuena" dentro del comienzo y no hay un borde seco al repetir.
    ir_n = int(.9 * SR)
    ir = np.zeros(n)
    ir[:ir_n] = rng.standard_normal(ir_n) * np.exp(-np.arange(ir_n) / SR * 5.5)
    ir[0] = 0
    ir /= np.sqrt(np.sum(ir ** 2))
    wet = np.fft.irfft(np.fft.rfft(body) * np.fft.rfft(ir), n)
    body = body + wet * .22
    return norm(np.tanh(body * 1.1), .85)


def main():
    save("sfx_click", click())
    save("sfx_pass", pass_kick())
    save("sfx_shot", shot_kick())
    save("sfx_post", post_hit())
    save("sfx_save", save_glove())
    save("sfx_whistle_short", whistle_short())
    save("sfx_whistle_end", whistle_end())
    save("sfx_goal", goal_roar())
    save("sfx_chance", chance_ooh())
    save("sfx_groan", groan())
    save("amb_stadium", stadium_loop())
    save("music_menu", music_menu())


if __name__ == "__main__":
    main()
