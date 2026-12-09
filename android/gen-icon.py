import os
from PIL import Image, ImageDraw, ImageFont

BASE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "res")
SIZES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}

FONT_CANDIDATES = [
    r"C:\Windows\Fonts\arialbd.ttf",
    r"C:\Windows\Fonts\msyhbd.ttc",
    r"C:\Windows\Fonts\segoeuib.ttf",
]


def pick_font(size):
    for p in FONT_CANDIDATES:
        if os.path.exists(p):
            try:
                return ImageFont.truetype(p, size)
            except Exception:
                continue
    return ImageFont.load_default()


def make(size):
    S = size * 4  # 先大图再缩小，边缘更干净
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)

    # 圆角底
    r = int(S * 0.24)
    for y in range(S):
        t = y / S
        color = (
            int(255 + (255 - 255) * t),
            int(106 + (150 - 106) * t),
            int(61 + (110 - 61) * t),
            255,
        )
        d.line([(0, y), (S, y)], fill=color)
    mask = Image.new("L", (S, S), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, S - 1, S - 1], radius=r, fill=255)
    img.putalpha(mask)

    # ¥ 字
    font = pick_font(int(S * 0.62))
    text = "¥"
    box = d.textbbox((0, 0), text, font=font)
    tw, th = box[2] - box[0], box[3] - box[1]
    d.text(((S - tw) / 2 - box[0], (S - th) / 2 - box[1]), text, font=font, fill=(255, 255, 255, 255))

    return img.resize((size, size), Image.LANCZOS)


for name, px in SIZES.items():
    folder = os.path.join(BASE, "mipmap-" + name)
    os.makedirs(folder, exist_ok=True)
    make(px).save(os.path.join(folder, "ic_launcher.png"))
    print(folder, px)

