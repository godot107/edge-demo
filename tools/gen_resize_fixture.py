"""Expected pixels for PillowResizeTest.kt: Pillow's resize (BILINEAR, reducing_gap=3) on
deterministic test images, written to android/app/src/test/resources/resize_fixture.txt.

The Kotlin test builds the same images from the same formula, so only outputs are stored.
Run from edge-demo/: .venv/bin/python tools/gen_resize_fixture.py
"""
import base64
from pathlib import Path

from PIL import Image

OUT = Path(__file__).resolve().parent.parent / "android/app/src/test/resources/resize_fixture.txt"
# (w, h): shapes the app meets: phone photos (4:3, both ways), the 1280x1024 sample, a near-target
# size (no reduce step), an upscale, and an odd size whose reduce leaves partial blocks.
CASES = [(1280, 1024), (4032, 3024), (3024, 4032), (500, 375), (150, 200), (100, 80), (1001, 757)]
SIZE = 144


def pixels(w: int, h: int) -> bytes:
    """Noise over a gradient (worst case for aliasing). Must match PillowResizeTest.image()."""
    out = bytearray(w * h * 3)
    s = 12345
    for y in range(h):
        for x in range(w):
            i = 3 * (y * w + x)
            for c in range(3):
                s = (s * 1103515245 + 12345) & 0x7FFFFFFF
                noise = (s >> 16) & 0x3F                      # 0..63
                out[i + c] = (((x * 7 + y * 3 + c * 60) & 0xFF) * 3 // 4 + noise) & 0xFF
    return bytes(out)


def target(w: int, h: int) -> tuple[int, int]:
    s = SIZE / min(w, h)
    return max(SIZE, round(w * s)), max(SIZE, round(h * s))


lines = []
for w, h in CASES:
    im = Image.frombytes("RGB", (w, h), pixels(w, h))
    tw, th = target(w, h)
    out = im.resize((tw, th), Image.BILINEAR, reducing_gap=3.0)
    lines.append(f"{w} {h} {tw} {th} {base64.b64encode(out.tobytes()).decode()}")
    print(w, h, "->", tw, th)
OUT.write_text("\n".join(lines) + "\n")
print("wrote", OUT, OUT.stat().st_size, "bytes")
