"""Generate the app icon (PNG for Android densities, ICO and PNG for Windows)."""
import os, sys
from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

def icon(size, rounded=True):
    s = size * 4  # supersample
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    # vertical gradient teal -> indigo
    grad = Image.new("RGBA", (s, s))
    gd = ImageDraw.Draw(grad)
    top, bot = (0x1f, 0xb8, 0xa6), (0x3b, 0x3f, 0xb8)
    for y in range(s):
        t = y / (s - 1)
        c = tuple(int(top[i] + (bot[i] - top[i]) * t) for i in range(3)) + (255,)
        gd.line([(0, y), (s, y)], fill=c)
    mask = Image.new("L", (s, s), 0)
    md = ImageDraw.Draw(mask)
    if rounded:
        md.rounded_rectangle([0, 0, s - 1, s - 1], radius=int(s * 0.22), fill=255)
    else:
        md.ellipse([0, 0, s - 1, s - 1], fill=255)
    img.paste(grad, (0, 0), mask)
    d = ImageDraw.Draw(img)
    w = (255, 255, 255, 255)
    # play triangle + pause bars
    cx, cy = s * 0.5, s * 0.5
    h = s * 0.40
    tx0 = s * 0.22
    d.polygon([(tx0, cy - h / 2), (tx0, cy + h / 2), (tx0 + h * 0.85, cy)], fill=w)
    bw = s * 0.085
    bx = s * 0.60
    r = bw * 0.35
    d.rounded_rectangle([bx, cy - h / 2, bx + bw, cy + h / 2], radius=r, fill=w)
    d.rounded_rectangle([bx + bw * 1.7, cy - h / 2, bx + bw * 2.7, cy + h / 2], radius=r, fill=w)
    return img.resize((size, size), Image.LANCZOS)

# Android launcher icons
dens = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
for name, px in dens.items():
    out = os.path.join(ROOT, "android", "res", f"mipmap-{name}")
    os.makedirs(out, exist_ok=True)
    icon(px).save(os.path.join(out, "ic_launcher.png"))

# Windows tray / exe icon
pc = os.path.join(ROOT, "pc-server")
big = icon(256)
big.save(os.path.join(pc, "icon.png"))
big.save(os.path.join(pc, "icon.ico"), sizes=[(16, 16), (24, 24), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)])
print("icons written")
