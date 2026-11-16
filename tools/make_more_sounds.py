#!/usr/bin/env python3
"""
Los sonidos que se sumaron después (premios, prensa, diario, firmas). Igual que make_sounds.py: todo sintetizado desde
cero, WAV mono de 22,05 kHz y 16 bits en app/src/main/res/raw/. No pisa los sonidos que ya existen.

    python3 tools/make_more_sounds.py

Nada de voces: el murmullo de la sala de prensa es ruido con forma de habla (sílabas y formantes que se mueven),
tan filtrado que no se entiende ninguna palabra.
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
    """Obturador de cámara de fotos (dos chasquidos) con el silbido del flash cargando."""
    x = np.zeros(int(SR * .45))
    for s, a in ((0, 1), (.055, .7)):
        n = int(.03 * SR)
        c = fft_filter(noise(.03), lo=1800, hi=9000) * np.exp(-np.arange(n) / SR * 160)
        c += np.sin(2 * np.pi * 900 * np.arange(n) / SR) * np.exp(-np.arange(n) / SR * 200) * .4
        place(x, s, c * a)
    t = t_axis(.3)
    whine = np.sin(2 * np.pi * np.cumsum(3800 + 2600 * t / .3) / SR) * np.exp(-t * 9) * .05
    place(x, .1, whine)
    return norm(x, .7)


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
    La sala de conferencias, en loop de 12 s: el murmullo de los periodistas (muchas "voces" de ruido con sílabas y
    formantes propios, sin palabras), alguna silla, papeles y cámaras que disparan. Todo es circular para que el loop
    no tenga costura.
    """
    dur = 12.0
    n = int(SR * dur)
    t = np.arange(n) / SR
    f = np.fft.rfftfreq(n, 1 / SR)
    babble = np.zeros(n)
    for _ in range(14):
        # Una "voz": ruido con dos formantes que suben y bajan, prendida y apagada al ritmo de las sílabas.
        spec = np.fft.rfft(rng.standard_normal(n))
        f1 = rng.uniform(380, 720)
        f2 = rng.uniform(1100, 1900)
        g = np.exp(-((f - f1) / (f1 * .35)) ** 2) + .55 * np.exp(-((f - f2) / (f2 * .3)) ** 2)
        voice = np.fft.irfft(spec * g, n)
        syl = fft_filter(rng.standard_normal(n), lo=2.5, hi=6.5, order=1)
        syl = np.clip(syl / np.std(syl), 0, None) ** 1.2
        # Habla de a ratos: frases y silencios (ciclos enteros en 12 s para que empalme).
        k = rng.integers(2, 6)
        phrase = np.clip(np.sin(2 * np.pi * k * t / dur + rng.uniform(0, 6.28)) + rng.uniform(-.2, .6), 0, 1)
        babble += voice / np.std(voice) * syl * phrase * rng.uniform(.4, 1)
    # Lejos y apagado: nadie se entiende.
    babble = fft_filter(babble, lo=180, hi=2400, order=2)
    babble = babble / np.max(np.abs(babble)) * .55
    room = fft_filter(rng.standard_normal(n), lo=60, hi=500) * .04
    x = babble + room
    # Cámaras, papeles y alguna silla.
    shutter = camera()
    for _ in range(7):
        place(x, rng.uniform(.2, dur - .6), shutter * rng.uniform(.12, .3))
    sheet = paper()
    for _ in range(3):
        place(x, rng.uniform(.2, dur - .6), sheet * rng.uniform(.1, .2))
    for _ in range(2):
        d = .35
        tt = t_axis(d)
        creak = np.sin(2 * np.pi * np.cumsum(180 + 90 * np.sin(2 * np.pi * 3 * tt)) / SR) * np.sin(np.pi * tt / d) * .06
        place(x, rng.uniform(.2, dur - .6), fft_filter(creak, hi=1600))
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
