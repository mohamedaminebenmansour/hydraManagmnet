"""T189: the PNG pictures of 28-role-sheets.mjs, small enough for a phone, in public/fiches/. Usage: python3 e2e/stories/sheets-to-webp.py <folder>"""
import sys
from pathlib import Path

from PIL import Image

ROLES = {"chef-equipe": (585, 900), "chef-chantier": (585, 900), "magasinier": (585, 900), "bureau": (1500, 960), "chef-projet": (1500, 960), "finance": (1500, 960), "gerant": (1500, 960)}
target = Path(__file__).parents[2] / "public" / "fiches"
target.mkdir(parents=True, exist_ok=True)
for role, size in ROLES.items():
    for n in range(1, 5):
        out = target / f"{role}-{n}.webp"
        Image.open(Path(sys.argv[1]) / f"{role}-{n}.png").convert("RGB").resize(size, Image.LANCZOS).save(out, quality=70, method=6)
        print(out.name, out.stat().st_size // 1000, "kB")
