#!/usr/bin/env python3
"""Draw the mod icon as 32x32 pixel art and write it upscaled 8x (256x256).

Usage: python3 tools/make_icon.py OUT.png
The same PNG serves fabric.mod.json and Modrinth.
"""
import struct
import sys
import zlib

N = 32
SCALE = 8


def hex_rgba(h):
    h = h.lstrip("#")
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4)) + (255,)


P = {k: hex_rgba(v) for k, v in {
    "bg": "#2b5d66", "bg_hi": "#3a7782", "bg_lo": "#1f454c", "bg_edge": "#163338",
    "out": "#3b2218",
    "sponge": "#e8b86a", "sponge_hi": "#f6d79a", "sponge_lo": "#c48a45", "sponge_dk": "#9c6430",
    "frost": "#f49ac1", "frost_hi": "#ffd6ea", "frost_lo": "#d46a9c",
    "berry": "#d8343b", "berry_dk": "#8e1d2a", "berry_hi": "#ffb3b3",
    "leaf": "#5bb04a",
    "c_out": "#1e2430", "c_body": "#5a6b85", "c_hi": "#7f91ad", "c_lo": "#46546b",
    "screen": "#a8e06a", "screen_dk": "#4f7a2e",
    "key": "#e6e9ef", "key_lo": "#b6bcc8", "key_acc": "#f08a3c", "key_acc_lo": "#b85e1f",
}.items()}
CLEAR = (0, 0, 0, 0)

img = [[CLEAR] * N for _ in range(N)]


def put(x, y, c):
    if 0 <= x < N and 0 <= y < N:
        img[y][x] = P[c] if isinstance(c, str) else c


# Background: rounded square with a lit top edge and a shaded bottom edge.
R = 5
def in_rounded(x, y, x0, y0, x1, y1, r):
    cx = min(max(x, x0 + r), x1 - r)
    cy = min(max(y, y0 + r), y1 - r)
    return (x - cx) ** 2 + (y - cy) ** 2 <= r * r + r * 0.6

for y in range(N):
    for x in range(N):
        if not in_rounded(x, y, 0, 0, N - 1, N - 1, R):
            continue
        edge = not all(in_rounded(x + dx, y + dy, 0, 0, N - 1, N - 1, R)
                       for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)))
        if edge:
            put(x, y, "bg_edge")
        elif not in_rounded(x, y - 1, 1, 1, N - 2, N - 2, R - 1) or y <= 1:
            put(x, y, "bg_hi")
        elif not in_rounded(x, y + 1, 1, 1, N - 2, N - 2, R - 1):
            put(x, y, "bg_lo")
        else:
            put(x, y, "bg")

# Snack: a round layer cake seen from slightly above.
CX, TOP, BOT, RX, RY = 13.5, 11, 21, 10.5, 4.2


def in_ellipse(x, y, cy):
    return ((x - CX) / RX) ** 2 + ((y - cy) / RY) ** 2 <= 1.0


cake = set()
for y in range(N):
    for x in range(N):
        if in_ellipse(x, y, TOP) or in_ellipse(x, y, BOT) or (
                TOP <= y <= BOT and abs(x - CX) <= RX):
            cake.add((x, y))

# Frosting drips: how far down the side the icing runs in each column.
drip = {}
for x in range(N):
    if abs(x - CX) > RX:
        continue
    base = TOP + RY * (1 - ((x - CX) / RX) ** 2) ** 0.5
    extra = (2, 2, 3, 1, 1, 2, 4, 3, 1, 1, 2, 3, 2, 1, 1, 3, 4, 2, 1, 1, 2, 3)
    drip[x] = base + extra[x % len(extra)]

for (x, y) in cake:
    rel = (x - CX) / RX
    if in_ellipse(x, y, TOP):
        # Top surface: frosting, lit from the upper left.
        top_y = TOP - RY * (1 - rel ** 2) ** 0.5
        if y - top_y < 1.2 and rel < 0.3:
            c = "frost_hi"
        elif rel > 0.55 or y > TOP + RY * 0.6 * (1 - rel ** 2) ** 0.5:
            c = "frost_lo" if rel > 0.3 else "frost"
        else:
            c = "frost"
    elif y <= drip.get(x, 0):
        c = "frost_lo" if rel > 0.45 else "frost"
    else:
        # Sponge side with a cream filling stripe.
        if abs(y - (TOP + BOT) / 2 - 2.5 - RY * 0.5 * (1 - rel ** 2) ** 0.5) < 0.6:
            c = "frost_hi" if rel < 0.4 else "frost"
        elif rel < -0.6:
            c = "sponge_hi"
        elif rel > 0.6:
            c = "sponge_dk"
        elif rel > 0.2:
            c = "sponge_lo"
        else:
            c = "sponge"
    put(x, y, c)

# Outline around the cake.
for y in range(N):
    for x in range(N):
        if (x, y) in cake:
            continue
        if any((x + dx, y + dy) in cake for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
            put(x, y, "out")

# Berries on top.
def berry(bx, by):
    for dx, dy in ((0, 0), (1, 0), (0, 1), (1, 1)):
        put(bx + dx, by + dy, "berry")
    put(bx + 1, by + 1, "berry_dk")
    put(bx, by, "berry_hi")
    for dx, dy in ((-1, 0), (-1, 1), (2, 0), (2, 1), (0, 2), (1, 2)):
        put(bx + dx, by + dy, "berry_dk")
    put(bx, by - 1, "leaf")
    put(bx + 1, by - 1, "out")

berry(7, 9)
berry(12, 7)
berry(17, 10)

# Calculator in the lower right, overlapping the cake.
X0, Y0, X1, Y1 = 18, 14, 29, 30
for y in range(Y0, Y1 + 1):
    for x in range(X0, X1 + 1):
        corner = (x in (X0, X1)) and (y in (Y0, Y1))
        if corner:
            continue
        if x in (X0, X1) or y in (Y0, Y1):
            put(x, y, "c_out")
        elif x == X0 + 1 or y == Y0 + 1:
            put(x, y, "c_hi")
        elif x == X1 - 1:
            put(x, y, "c_lo")
        else:
            put(x, y, "c_body")
# Screen.
for y in range(Y0 + 2, Y0 + 7):
    for x in range(X0 + 2, X1 - 1):
        put(x, y, "screen_dk" if y == Y0 + 2 or x == X0 + 2 else "screen")
# Digits on the screen: a little "=" sign.
for x in range(X1 - 5, X1 - 2):
    put(x, Y0 + 3, "screen_dk")
    put(x, Y0 + 5, "screen_dk")
# Keys: 3 columns x 3 rows of 2x2 keys; the last one is the accent "=" key.
for row in range(3):
    for col in range(3):
        kx = X0 + 2 + col * 3
        ky = Y0 + 8 + row * 3
        accent = row == 2 and col == 2
        hi, lo = ("key_acc", "key_acc_lo") if accent else ("key", "key_lo")
        put(kx, ky, hi)
        put(kx + 1, ky, hi)
        put(kx, ky + 1, lo)
        put(kx + 1, ky + 1, lo)


def write_png(path, pixels, scale):
    w = h = N * scale
    raw = bytearray()
    for y in range(h):
        raw.append(0)
        row = pixels[y // scale]
        for x in range(w):
            raw.extend(row[x // scale])

    def chunk(tag, data):
        c = struct.pack(">I", len(data)) + tag + data
        return c + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    with open(path, "wb") as f:
        f.write(b"\x89PNG\r\n\x1a\n")
        f.write(chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)))
        f.write(chunk(b"IDAT", zlib.compress(bytes(raw), 9)))
        f.write(chunk(b"IEND", b""))


write_png(sys.argv[1], img, SCALE)
