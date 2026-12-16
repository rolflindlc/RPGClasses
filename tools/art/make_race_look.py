#!/usr/bin/env python3
"""Genera las texturas de los rasgos visuales de raza (orejas, cuernos, colas...) en
src/main/resources/assets/rites_and_paths/textures/entity/race_look/. Son casi blancas porque el juego las tiñe con el
color de cada ranura (RaceLookLayer): base.png (piezas opacas y brillantes, con un ligero grano) y shell.png (gelatina
translúcida del Slime, con brillos).

Uso: python3 -I tools/art/make_race_look.py src/main/resources
"""
import os
import random
import sys

from PIL import Image


def main(out):
    d = os.path.join(out, "assets", "rites_and_paths", "textures", "entity", "race_look")
    os.makedirs(d, exist_ok=True)
    rnd = random.Random(1612)
    base = Image.new("RGBA", (64, 64))
    for y in range(64):
        for x in range(64):
            v = 232 + rnd.randint(-14, 14) - (6 if (x + y) % 7 == 0 else 0)
            base.putpixel((x, y), (v, v, v, 255))
    base.save(os.path.join(d, "base.png"))
    shell = Image.new("RGBA", (64, 64))
    for y in range(64):
        for x in range(64):
            a = 150 + rnd.randint(-20, 20)
            v = 235
            if rnd.random() < 0.04:
                v, a = 255, 210
            shell.putpixel((x, y), (v, v, v, a))
    shell.save(os.path.join(d, "shell.png"))


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "src/main/resources")
