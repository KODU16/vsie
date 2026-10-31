"""Convert approved icon artwork into strict 16x16 inventory textures and a nearest-neighbor preview."""
from pathlib import Path
import argparse
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
NAMES = ("custom_turret_terminal", "custom_turret_placer", "region_obj_export_tool", "world_obj_tool", "world_obj_tool_symmetry")
# A compact shared palette keeps all five tools consistent with the existing grey/cyan terminals.
PALETTE = tuple(tuple(bytes.fromhex(value)) for value in (
    "252b33", "424954", "67717e", "909ca8", "bbc6ce", "e0e6e9", "f7fafb",
    "064568", "086b9b", "088fca", "12bce0", "53e2f0", "a4f4fa", "a75d10", "f6bc31"))

def prepare(source: Path, name: str = "") -> Image.Image:
    # Sample hard pixels rather than blending across outlines or adding subpixel shading.
    sprite = Image.open(source).convert("RGBA").resize((16, 16), Image.Resampling.NEAREST)
    pixels = []
    for r, g, b, a in (sprite.getpixel((x, y)) for y in range(16) for x in range(16)):
        if a < 128:
            pixels.append((0, 0, 0, 0))
        else:
            colour = min(PALETTE, key=lambda c: sum((v - w) ** 2 for v, w in zip(c, (r, g, b))))
            pixels.append((*colour, 255))
    sprite.putdata(pixels)
    if name:
        clarify_screen(sprite, name)
    return sprite

def clarify_screen(sprite: Image.Image, name: str):
    # Locate the largest blue screen; keep housing/handles intact while simplifying tiny UI glyphs.
    pending = {(x, y) for y in range(16) for x in range(16)
               if (p := sprite.getpixel((x, y)))[3] and p[2] > p[0] + 24 and p[1] > p[0] + 15}
    groups = []
    while pending:
        todo = [pending.pop()]; group = set(todo)
        while todo:
            x, y = todo.pop()
            for point in ((x-1, y), (x+1, y), (x, y-1), (x, y+1)):
                if point in pending:
                    pending.remove(point); group.add(point); todo.append(point)
        groups.append(group)
    if not groups:
        return
    screen = max(groups, key=len)
    x0, y0 = min(x for x, y in screen), min(y for x, y in screen)
    x1, y1 = max(x for x, y in screen), max(y for x, y in screen)
    w, h = x1 - x0 + 1, y1 - y0 + 1
    if w < 3 or h < 3:
        return
    def pixel(x, y, color):
        if 0 <= x < w and 0 <= y < h:
            sprite.putpixel((x0 + x, y0 + y), (*PALETTE[color], 255))
    cx, cy = w // 2, h // 2
    if name == "custom_turret_terminal":
        for x in range(w):
            for y in range(h):
                pixel(x, y, 8 if x % 3 == 0 or y % 3 == 0 else 10)
        pixel(cx, cy, 12); pixel(cx - 1, cy, 6)
    elif name == "custom_turret_placer":
        for x, y in ((cx, cy), (cx-1, cy), (cx+1, cy), (cx, cy-1), (cx, cy+1)):
            pixel(x, y, 12)
    elif name == "region_obj_export_tool":
        pixel(cx, cy-1, 7); pixel(cx, cy, 7)
        for x in (cx-1, cx, cx+1):
            pixel(x, cy+1, 7)
        pixel(cx, cy+2, 7)
        for x, y in ((0, 0), (w-1, 0), (0, h-1), (w-1, h-1)):
            pixel(x, y, 6)
    elif name == "world_obj_tool":
        pixel(cx-1, cy-1, 6); pixel(cx, cy-1, 4)
        pixel(cx-1, cy, 4); pixel(cx, cy, 3); pixel(cx, cy+1, 14)
    else:
        for y in range(h):
            pixel(cx, y, 7)
        for y in (cy-1, cy):
            pixel(cx-1, y, 6); pixel(cx+1, y, 6)
        pixel(cx, h-1, 14)

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in NAMES:
        parser.add_argument("--" + name.replace("_", "-"), type=Path, required=True)
    args = parser.parse_args()
    target = ROOT / "src/main/resources/assets/vsie/textures/item"
    target.mkdir(parents=True, exist_ok=True)
    preview = Image.new("RGB", (5 * 192, 224), "#303842")
    draw = ImageDraw.Draw(preview)
    for index, name in enumerate(NAMES):
        sprite = prepare(getattr(args, name), name)
        sprite.save(target / (name + ".png"), optimize=True)
        # Preview enlargement never changes the actual 16x16 resources shipped in the mod.
        preview.paste(sprite.resize((160, 160), Image.Resampling.NEAREST), (index * 192 + 16, 16), sprite.resize((160, 160), Image.Resampling.NEAREST))
        draw.text((index * 192 + 8, 186), name.replace("custom_turret_", ""), fill="white")
        draw.text((index * 192 + 8, 202), "16 x 16", fill="#85d7ef")
        print(name + ": 16x16 RGBA")
    output = ROOT / "output/custom-system-icons"
    output.mkdir(parents=True, exist_ok=True)
    preview.save(output / "preview.png")

if __name__ == "__main__":
    main()
