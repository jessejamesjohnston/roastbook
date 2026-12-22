"""Run: python tools/screenshots/test_bags.py  (needs pillow).

Writes the demo journal of demo_backup.py where the unit tests' reference pictures read it: one bag
photo per coffee and bags.json with what each bag says, in app/src/test/resources/bags/.
"""
import json, os
from PIL import Image
from demo_backup import COFFEES, draw_bag, tints

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../app/src/test/resources/bags")

def main():
    os.makedirs(OUT, exist_ok=True)
    rows = []
    for i, c in enumerate(COFFEES):
        slug = c["coffee_name"].lower().replace(" ", "-")
        photo = draw_bag(c, "front", i * 10).crop((0, 150, 1200, 1490))
        # The whole bag in a square: the tabletop carries on to both sides.
        square = photo.crop((0, 0, 4, 1340)).resize((1340, 1340))
        square.paste(photo, (70, 0))
        square.resize((640, 640), Image.LANCZOS).save(os.path.join(OUT, slug + ".webp"), "WEBP", quality=82, method=6)
        rows.append({k: v for k, v in c.items() if k not in ("bag", "hue", "source")} | {"slug": slug} | tints(c["hue"]))
    with open(os.path.join(OUT, "bags.json"), "w") as f:
        json.dump(rows, f, indent=1, ensure_ascii=False)
        f.write("\n")
    print(len(rows), "bags in", os.path.normpath(OUT))

if __name__ == "__main__":
    main()
