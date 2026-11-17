#!/usr/bin/env python3
"""
Los sonidos que se sumaron después (premios, prensa, diario, firmas). Igual que make_sounds.py: todo sintetizado desde
cero, WAV mono de 22,05 kHz y 16 bits en app/src/main/res/raw/. No pisa los sonidos que ya existen.

    python3 tools/make_more_sounds.py

Nada de voces: la sala de prensa suena a un colchón musical suave con el aire de la sala y alguna cámara lejos.
"""
import os
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(__file__))
from make_sounds import SR, env_ar, fft_filter, noise, norm, save, t_axis  # noqa: E402

rng = np.random.default_rng(2010)


def place(buf, start_s, sig):
    s = int(start_s * SR)
    n = min(len(sig), len(buf) - s)
    if n > 0:
        buf[s:s + n] += sig[:n]


def bell(f, dur, decay, partials=((1, 1), (2.76, .45), (5.4, .25), (8.9, .12))):
    """Campanita metálica: parciales inarmónicos que se apagan a distinto ritmo."""
    t = t_axis(dur)
    x = np.zeros_like(t)
    for k, a in partials:
        x += a * np.sin(2 * np.pi * f * k * t) * np.exp(-t * decay * (1 + k * .35))
    return x * env_ar(len(t), .001, .02)


# ------------------------------------------------------------------ premios

def coin():
    """Moneda: dos golpes de campanita, el segundo más agudo."""
    x = np.zeros(int(SR * .5))
    place(x, 0, bell(1976, .2, 22) * .8)
    place(x, .065, bell(2637, .43, 9))
    return norm(x, .8)


def jackpot():
    """El premio gordo: lluvia de monedas, arpegio que sube y un brillo que queda."""
    dur = 1.9
    x = np.zeros(int(SR * dur))
    for i in range(22):
        s = .02 + i * .045 + rng.uniform(-.012, .012)
        f = rng.choice([1976, 2349, 2637, 2960, 3136])
        place(x, s, bell(f * rng.uniform(.98, 1.02), .25, 18) * rng.uniform(.25, .5))
    for i, m in enumerate([72, 76, 79, 84, 88]):
        f = 440 * 2 ** ((m - 69) / 12)
        t = t_axis(.5)
        tone = (np.sign(np.sin(2 * np.pi * f * t)) * .3 + np.sin(2 * np.pi * f * t) * .5) * np.exp(-t * 6)
        place(x, .08 + i * .085, fft_filter(tone, hi=6000) * env_ar(len(t), .004, .05) * .55)
    t = t_axis(dur)
    shimmer = fft_filter(noise(dur), lo=5500) * np.exp(-np.maximum(t - .5, 0) * 3) * np.minimum(t / .5, 1) * .12
    return norm((x + shimmer) * env_ar(len(t), .002, .3), .9)


# ------------------------------------------------------------------ hinchada y aplausos

def claps(dur, rate, lo=900, hi=5200):
    x = np.zeros(int(SR * dur))
    n = int(.045 * SR)
    for _ in range(int(dur * rate)):
        s = rng.uniform(0, dur - .05)
        c = fft_filter(noise(.045), lo=lo * rng.uniform(.8, 1.3), hi=hi) * np.exp(-np.arange(n) / SR * rng.uniform(70, 110))
        place(x, s, c * rng.uniform(.3, 1))
    return x


def applause():
    """Aplausos de sala: muchas palmas que crecen y se apagan."""
    dur = 2.6
    t = t_axis(dur)
    x = claps(dur, 260)
    shape = np.minimum(t / .25, 1) * np.exp(-np.maximum(t - 1.3, 0) * 2.2)
    return norm(x * shape * env_ar(len(t), .01, .2), .75)


def cheer():
    """Un festejo corto de tribuna: un "¡eh!" de muchos (ruido con formante) y palmas. Sin palabras."""
    dur = 1.8
    t = t_axis(dur)
    n = len(t)
    spec = np.fft.rfft(noise(dur))
    f = np.fft.rfftfreq(n, 1 / SR)
    g = np.exp(-((f - 620) / 260) ** 2) + .7 * np.exp(-((f - 1350) / 420) ** 2) + .25 * np.exp(-((f - 2600) / 700) ** 2)
    roar = np.fft.irfft(spec * g, n)
    roar = roar / np.max(np.abs(roar))
    swell = np.minimum(t / .12, 1) ** .6 * np.exp(-np.maximum(t - .45, 0) * 1.9)
    x = roar * swell * .8 + claps(dur, 120) * .35 * np.exp(-t * .9)
    return norm(x * env_ar(n, .005, .25), .8)


# ------------------------------------------------------------------ prensa y diario

def camera():
    """
    Obturador de una cámara réflex: el espejo que sube y la cortina que cierra (dos chasquidos secos con la resonancia
    del cuerpo de la cámara). Sin el silbido del flash. Tiene su propio azar para no cambiar los otros sonidos.
    """
    r = np.random.default_rng(77)
    x = np.zeros(int(SR * .32))

    def snap(gain, bright):
        n = int(.05 * SR)
        tt = np.arange(n) / SR
        burst = fft_filter(r.standard_normal(n), lo=1600, hi=8000) * np.exp(-tt * 300)
        burst /= np.max(np.abs(burst))
        body = sum(a * np.sin(2 * np.pi * f * tt) * np.exp(-tt * d) for f, a, d in ((1180, .5, 150), (2420, .35, 190), (3950, .2, 260)))
        thunk = np.sin(2 * np.pi * 135 * tt) * np.exp(-tt * 85) * .45
        return (burst * .9 * bright + body * .45 + thunk) * env_ar(n, .0004, .01) * gain

    place(x, 0, snap(1, 1))
    place(x, .068, snap(.7, .75))
    return norm(fft_filter(x, lo=90), .7)


def paper():
    """Diario que se abre: un roce de papel que cruza (ruido de banda alta con chasquidos)."""
    dur = .5
    t = t_axis(dur)
    x = fft_filter(noise(dur), lo=1500, hi=8000) * np.sin(np.pi * np.minimum(t / dur, 1)) ** 1.3
    crinkle = np.zeros_like(t)
    for _ in range(26):
        s = int(rng.uniform(.03, dur - .04) * SR)
        m = int(.006 * SR)
        crinkle[s:s + m] += rng.standard_normal(m) * rng.uniform(.3, .9)
    x = x * .6 + fft_filter(crinkle, lo=2500) * .5
    return norm(x * env_ar(len(t), .01, .08), .6)


def notify():
    """Aviso suave (una decisión o una oferta que llega): dos notas de campanita, la segunda arriba."""
    x = np.zeros(int(SR * .9))
    place(x, 0, bell(1046.5, .5, 7, ((1, 1), (2, .3), (3, .12))) * .8)
    place(x, .12, bell(1568, .75, 5.5, ((1, 1), (2, .3), (3, .12))))
    return norm(x, .6)


def pen():
    """Firma: la birome que raspa el papel en tres trazos."""
    dur = .75
    x = np.zeros(int(SR * dur))
    for s, d in ((0, .2), (.24, .16), (.44, .26)):
        t = t_axis(d)
        stroke = fft_filter(noise(d), lo=2200, hi=7000)
        stroke *= (.6 + .4 * np.sin(2 * np.pi * rng.uniform(14, 22) * t)) * np.sin(np.pi * t / d) ** .7
        place(x, s, stroke)
    return norm(x, .55)


def press_room():
    """
    La sala de conferencias, en loop de 12 s. Nada de murmullo de ruido: un colchón musical suave y cálido (cuatro
    acordes con notas que se funden y un piano eléctrico que puntea de a ratos), el aire de la sala muy bajito y alguna
    cámara lejos. La reverberación es circular (convolución por FFT), así el final empalma con el principio sin costura.
    """
    r = np.random.default_rng(424)
    dur = 12.0
    n = int(SR * dur)
    t = np.arange(n) / SR

    def hz(m):
        return 440 * 2 ** ((m - 69) / 12)

    # Am9 → Fmaj7 → Cmaj7/E → G6sus: tranquilo, ni triste ni de fiesta. Tres segundos cada uno.
    chords = [(45, 57, 60, 64, 71), (41, 57, 60, 64, 69), (40, 55, 60, 64, 71), (43, 55, 62, 64, 69)]
    seg = dur / len(chords)
    pad = np.zeros(n)
    for i, notes in enumerate(chords):
        # Envolvente periódica: sube despacio, se sostiene y se funde con el acorde siguiente (también el último con el
        # primero, dando la vuelta).
        start = i * seg
        d = (t - start) % dur
        fade = .9
        env = np.clip(d / fade, 0, 1) * np.clip((seg + fade - d) / fade, 0, 1)
        env = np.sin(env * np.pi / 2) ** 2
        for m in notes:
            f = hz(m)
            # Ciclos enteros en 12 s para que la onda también empalme.
            for det in (-.0018, .0018):
                ff = round(f * (1 + det) * dur) / dur
                ph = r.uniform(0, 2 * np.pi)
                w = np.sin(2 * np.pi * ff * t + ph) + .18 * np.sin(4 * np.pi * ff * t + ph) + .06 * np.sin(6 * np.pi * ff * t + ph)
                pad += w * env * (.55 if m < 50 else .32)
    pad = fft_filter(pad, lo=50, hi=2600)
    pad /= np.max(np.abs(pad))

    # Piano eléctrico suave: una nota del acorde cada tanto, arriba.
    keys = np.zeros(n)
    tops = [(69, 72, 76), (69, 72, 77), (67, 72, 76), (67, 71, 74)]
    for i, notes in enumerate(tops):
        for j, when in enumerate((.35, 1.4, 2.2)):
            m = notes[(j + i) % len(notes)]
            nt = t_axis(2.4)
            f = hz(m)
            tone = (np.sin(2 * np.pi * f * nt) + .25 * np.sin(2 * np.pi * 2 * f * nt) * np.exp(-nt * 3)
                    + .08 * np.sin(2 * np.pi * 7 * f * nt) * np.exp(-nt * 18))
            tone *= np.exp(-nt * 1.8) * env_ar(len(nt), .006, .3) * r.uniform(.6, .9)
            s0 = int((i * seg + when) * SR)
            idx = (s0 + np.arange(len(tone))) % n
            np.add.at(keys, idx, tone)
    keys = keys / np.max(np.abs(keys))

    dry = pad * .62 + keys * .3
    # Reverb de sala: cola de ruido que se apaga en ~2 s, aplicada en círculo.
    ir_t = np.arange(int(2.2 * SR)) / SR
    ir = fft_filter(r.standard_normal(len(ir_t)), lo=200, hi=4500) * np.exp(-ir_t * 3.2)
    ir_full = np.zeros(n)
    ir_full[:len(ir)] = ir
    wet = np.fft.irfft(np.fft.rfft(dry) * np.fft.rfft(ir_full), n)
    wet /= np.max(np.abs(wet))
    x = dry * .7 + wet * .45

    # El aire de la sala, apenas.
    air = fft_filter(r.standard_normal(n), lo=40, hi=320)
    x += air / np.max(np.abs(air)) * .035
    # Dos o tres cámaras lejos, bajitas.
    shutter = camera()
    for s0 in (2.1, 6.7, 9.9):
        place(x, s0, shutter * .09)
    return norm(x, .5)


def main():
    save("sfx_coin", coin())
    save("sfx_jackpot", jackpot())
    save("sfx_applause", applause())
    save("sfx_cheer", cheer())
    save("sfx_camera", camera())
    save("sfx_paper", paper())
    save("sfx_notify", notify())
    save("sfx_pen", pen())
    save("amb_press", press_room())


if __name__ == "__main__":
    main()
