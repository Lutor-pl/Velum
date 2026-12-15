#!/usr/bin/env python3
# Velum
# Copyright © 2026 Lutor (https://github.com/Lutor-pl)
# Zeichnet Symbol und TV-Banner (dunkler Petrol-Verlauf, nach außen fast schwarz). Aufruf: make_icons.py <res-ordner> <roboto.ttf>
import sys, os, math
import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageFilter

STOPS = [(0.0, (0x1D, 0x3B, 0x45)), (0.5, (0x10, 0x25, 0x2D)), (0.85, (0x07, 0x11, 0x16)), (1.0, (0x03, 0x08, 0x0A))]

def radial(w, h, cx, cy, rx, ry):
    y, x = np.mgrid[0:h, 0:w]
    d = np.sqrt(((x - cx * w) / (rx * w)) ** 2 + ((y - cy * h) / (ry * h)) ** 2).clip(0, 1)
    out = np.zeros((h, w, 3))
    for (a, ca), (b, cb) in zip(STOPS, STOPS[1:]):
        m = (d >= a) & (d <= b)
        t = ((d - a) / (b - a))[m][:, None]
        out[m] = np.array(ca) * (1 - t) + np.array(cb) * t
    return out

def glow(img, cx, cy, rx, ry, color, alpha):
    h, w, _ = img.shape
    y, x = np.mgrid[0:h, 0:w]
    d = np.sqrt(((x - cx * w) / (rx * w)) ** 2 + ((y - cy * h) / (ry * h)) ** 2)
    a = (np.clip(1 - d, 0, 1) ** 2 * alpha)[..., None]
    return img * (1 - a) + np.array(color) * a

def rounded_mask(w, h, r):
    m = Image.new('L', (w, h), 0); ImageDraw.Draw(m).rounded_rectangle([0, 0, w - 1, h - 1], r, fill=255); return m

def photo_glyph(size):
    """Foto-Kachel mit weißem Rahmen, Bergen und orangem Punkt (Symbol-Entwurf D)."""
    s = size / 120
    im = Image.new('RGBA', (size, size), (0, 0, 0, 0))
    # Himmel
    sky = Image.new('RGBA', (int(72 * s), int(62 * s)))
    sd = ImageDraw.Draw(sky)
    for yy in range(sky.height):
        t = yy / max(1, sky.height - 1)
        c = tuple(int(a * (1 - t) + b * t) for a, b in zip((0xA9, 0xC8, 0xE6), (0xE8, 0xEE, 0xF4)))
        sd.line([(0, yy), (sky.width, yy)], fill=c + (255,))
    m = rounded_mask(sky.width, sky.height, int(12 * s))
    im.paste(sky, (int(24 * s), int(28 * s)), m)
    d = ImageDraw.Draw(im)
    pts = [(26, 78), (46, 58), (58, 68), (72, 52), (94, 74), (94, 86), (26, 86)]
    mountains = Image.new('L', (size, size), 0)
    ImageDraw.Draw(mountains).polygon([(x * s, y * s) for x, y in pts], fill=255)
    clip = Image.new('L', (size, size), 0); clip.paste(m, (int(24 * s), int(28 * s)))
    im.paste((0x2E, 0x4A, 0x5C, 255), (0, 0), Image.fromarray(np.minimum(np.array(mountains), np.array(clip))))
    d.rounded_rectangle([24 * s, 28 * s, 96 * s, 90 * s], int(12 * s), outline=(255, 255, 255, 235), width=max(2, int(2.5 * s)))
    r = 9 * s
    d.ellipse([92 * s - r - 3 * s, 30 * s - r - 3 * s, 92 * s + r + 3 * s, 30 * s + r + 3 * s], fill=(0x07, 0x11, 0x16, 255))
    d.ellipse([92 * s - r, 30 * s - r, 92 * s + r, 30 * s + r], fill=(0xF5, 0xA5, 0x24, 255))
    return im

def icon(px):
    S = 4; w = px * S
    bg = radial(w, w, 0.55, 0.42, 0.75, 0.75)
    img = Image.fromarray(bg.astype('uint8')).convert('RGBA')
    img.alpha_composite(photo_glyph(w))
    mask = rounded_mask(w, w, int(26 / 120 * w))
    out = Image.new('RGBA', (w, w), (0, 0, 0, 0)); out.paste(img, (0, 0), mask)
    return out.resize((px, px), Image.LANCZOS)

def banner_icon(w, h, share=0.95):
    """App-Kachel ohne Schriftzug: nur das Fotosymbol (ohne Quadrat), groß und mittig."""
    S = 3; W, H = w * S, h * S
    bg = radial(W, H, 0.52, 0.46, 0.72, 0.88)
    bg = glow(bg, 0.78, 0.18, 0.38, 0.55, (70, 110, 120), 0.35)
    img = Image.fromarray(bg.clip(0, 255).astype('uint8')).convert('RGBA')
    g = photo_glyph(int(H * share))
    img.alpha_composite(g, (int((W - g.width) / 2), int((H - g.height) / 2)))
    return img.resize((w, h), Image.LANCZOS)

def banner(w, h, font_path):
    S = 3; W, H = w * S, h * S
    bg = radial(W, H, 0.52, 0.46, 0.72, 0.88)
    bg = glow(bg, 0.78, 0.18, 0.38, 0.55, (70, 110, 120), 0.35)
    img = Image.fromarray(bg.clip(0, 255).astype('uint8')).convert('RGBA')
    ic = icon(int(H * 0.36)).resize((int(H * 0.36), int(H * 0.36)))
    big = ImageFont.truetype(font_path, int(H * 0.165)); big.set_variation_by_axes([700, 100])
    small = ImageFont.truetype(font_path, int(H * 0.047)); small.set_variation_by_axes([500, 100])
    d = ImageDraw.Draw(img)
    tw = max(d.textlength('Velum', font=big), d.textlength('Fotos auf dem Fernseher', font=small))
    gap = H * 0.08
    x0 = (W - (ic.width + gap + tw)) / 2
    img.alpha_composite(ic, (int(x0), int((H - ic.height) / 2)))
    tx = x0 + ic.width + gap
    d.text((tx, H * 0.36), 'Velum', font=big, fill=(255, 255, 255, 255))
    d.text((tx + 2 * S, H * 0.585), 'Fotos auf dem Fernseher', font=small, fill=(0xF5, 0xA5, 0x24, 255))
    return img.resize((w, h), Image.LANCZOS)

if __name__ == '__main__':
    res, font = sys.argv[1], sys.argv[2]
    for name, px in [('mdpi', 48), ('hdpi', 72), ('xhdpi', 96), ('xxhdpi', 144), ('xxxhdpi', 192)]:
        os.makedirs(f'{res}/mipmap-{name}', exist_ok=True); icon(px).save(f'{res}/mipmap-{name}/ic_launcher.png')
    for name, (w, h) in [('xhdpi', (320, 180)), ('xxxhdpi', (640, 360))]:
        os.makedirs(f'{res}/drawable-{name}', exist_ok=True); banner_icon(w, h).convert('RGB').save(f'{res}/drawable-{name}/banner.png')
    print('ok')
