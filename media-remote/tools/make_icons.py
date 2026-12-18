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

# --- Notification / lock-screen icons (white on transparent, 24 dp) --------
from PIL import ImageFont
FONT = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"

def seek_icon(px, forward):
    k = px * 8 / 24.0  # supersampled units per dp
    S = px * 8
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    w = (255, 255, 255, 255)
    cx, cy, r, sw = 12 * k, 13 * k, 8.2 * k, 2.0 * k
    box = [cx - r, cy - r, cx + r, cy + r]
    # arc from the top, clockwise, leaving a gap at the upper left
    d.arc(box, start=-90, end=205, fill=w, width=int(sw))
    # arrowhead at the top end, pointing left (counter-clockwise)
    top = cy - r + sw / 2
    d.polygon([(cx - 3.6 * k, top), (cx + 0.6 * k, top - 3.4 * k), (cx + 0.6 * k, top + 3.4 * k)], fill=w)
    f = ImageFont.truetype(FONT, int(7.6 * k))
    d.text((cx, cy + 0.3 * k), "10", font=f, fill=w, anchor="mm")
    if forward:
        img = img.transpose(Image.FLIP_LEFT_RIGHT)
        # the digits must not be mirrored: redraw them
        d = ImageDraw.Draw(img)
        d.ellipse([cx - r + sw, cy - r + sw, cx + r - sw, cy + r - sw], fill=(0, 0, 0, 0))
        d.text((cx, cy + 0.3 * k), "10", font=f, fill=w, anchor="mm")
    return img.resize((px, px), Image.LANCZOS)

for name, px in {"mdpi": 24, "hdpi": 36, "xhdpi": 48, "xxhdpi": 72, "xxxhdpi": 96}.items():
    out = os.path.join(ROOT, "android", "res", f"drawable-{name}")
    os.makedirs(out, exist_ok=True)
    seek_icon(px, False).save(os.path.join(out, "ic_back10.png"))
    seek_icon(px, True).save(os.path.join(out, "ic_fwd10.png"))
print("notification icons written")

# --- Web remote icons (iPhone home screen / browsers) -----------------------
def full_bleed(size):
    """Square gradient with the glyph and no rounded corners: iOS rounds them."""
    s = size
    img = Image.new("RGB", (s, s))
    d = ImageDraw.Draw(img)
    top, bot = (0x1f, 0xb8, 0xa6), (0x3b, 0x3f, 0xb8)
    for y in range(s):
        t = y / (s - 1)
        d.line([(0, y), (s, y)], fill=tuple(int(top[i] + (bot[i] - top[i]) * t) for i in range(3)))
    glyph = icon(s)
    px, gp = glyph.load(), img.load()
    for y in range(s):
        for x in range(s):
            r, g, b, a = px[x, y]
            if a > 0 and r > 200 and g > 200 and b > 200:
                k = a / 255.0
                o = gp[x, y]
                gp[x, y] = tuple(int(o[i] * (1 - k) + 255 * k) for i in range(3))
    return img

web = os.path.join(ROOT, "pc-server", "web")
os.makedirs(web, exist_ok=True)
full_bleed(180).save(os.path.join(web, "apple-touch-icon.png"))
icon(192).save(os.path.join(web, "icon-192.png"))
print("web icons written")
