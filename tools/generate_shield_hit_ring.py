"""Generate the shield ripple's antialiased, white-tintable ring; no runtime particle simulation."""
from pathlib import Path
import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / "src/main/resources/assets/vsie/textures/fx/shield_hit_ring.png"


def main():
    # Supersampling gives the narrow ring smooth transparent edges under oblique viewing.
    side, samples = 512, 4
    xy = (np.arange(side * samples, dtype=np.float32) + 0.5) / (side * samples) * 2 - 1
    x, y = np.meshgrid(xy, xy)
    radius = np.hypot(x, y)
    angle = np.arctan2(y, x)
    # Small baked intensity variations retain the old sparkling perimeter without individual particles.
    grains = 0.72 + 0.16 * np.cos(angle * 97) + 0.12 * np.cos(angle * 151 + 0.8)
    core = np.exp(-((radius - 0.82) / 0.012) ** 2)
    halo = 0.22 * np.exp(-((radius - 0.82) / 0.035) ** 2)
    alpha = np.clip((core + halo) * grains, 0, 1)
    rgba = np.full((side * samples, side * samples, 4), 255, dtype=np.uint8)
    rgba[:, :, 3] = np.rint(alpha * 255).astype(np.uint8)
    image = Image.fromarray(rgba).resize((side, side), Image.Resampling.LANCZOS)
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    image.save(OUTPUT, optimize=True)
    print(f"Generated {OUTPUT.name}: {image.size}, RGBA")


if __name__ == "__main__":
    main()
