# Provisional textures for the subclasses reworked after the 29-11-2026 playtest: 18x18 effect icons.
# Final art will be Laira's.
# Usage: python3 -I tools/art/make_rework.py src/main/resources
import math
import os
import sys

from PIL import Image

OUT = sys.argv[1]
TEX = os.path.join(OUT, "assets", "rites_and_paths", "textures", "mob_effect")
os.makedirs(TEX, exist_ok=True)
N = 18


def canvas():
    im = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    return im, im.load()


def ring(px, cx, cy, r0, r1, col, squash=1.0):
    for y in range(N):
        for x in range(N):
            d = math.hypot(x - cx, (y - cy) / squash)
            if r0 <= d <= r1:
                px[x, y] = col


def disc(px, cx, cy, r, col):
    for y in range(N):
        for x in range(N):
            if (x - cx) ** 2 + (y - cy) ** 2 <= r * r:
                px[x, y] = col


def rect(px, x0, y0, x1, y1, col):
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            px[x, y] = col


def save(im, name):
    im.save(os.path.join(TEX, name + ".png"))


GOLD = (240, 205, 100, 255)
GOLD_D = (170, 128, 46, 255)
WHITE = (252, 248, 230, 255)

# Consecrated Ground: golden ring on the floor with a small cross of light.
im, px = canvas()
ring(px, 8.5, 12, 5.5, 7.5, GOLD_D, squash=0.45)
ring(px, 8.5, 12, 4.5, 6.0, GOLD, squash=0.45)
rect(px, 8, 2, 9, 10, WHITE)
rect(px, 6, 4, 11, 5, WHITE)
save(im, "consecrated")

GREEN = (120, 170, 60, 255)
GREEN_D = (70, 100, 30, 255)
RED = (170, 40, 40, 255)
# Parasite (Plague Host): a coiled green worm with a red maw.
im, px = canvas()
ring(px, 8.5, 9, 4, 6.5, GREEN_D)
ring(px, 8.5, 9, 4.5, 5.8, GREEN)
disc(px, 13, 5, 2, RED)
disc(px, 13, 5, 0.8, (30, 10, 10, 255))
save(im, "parasite")

BLUE = (130, 190, 255, 255)
BLUE_D = (60, 110, 190, 255)
# Spin scan (Scan Vision): an eye with a spiral pupil.
im, px = canvas()
ring(px, 8.5, 8.5, 6, 7.5, BLUE_D, squash=0.55)
ring(px, 8.5, 8.5, 2.5, 4, BLUE)
disc(px, 8.5, 8.5, 1.2, (40, 20, 60, 255))
save(im, "scanned")
