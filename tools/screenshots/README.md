# README images

Every image in `docs/images/` is made from invented data: twelve coffees from fictional roasters
(Larkmoor Coffee, Northwind Roasters, Stillwick Roasters, Sable & Rye Coffee) with bags drawn by a
script. No real journal, photo or account appears in any of them.

| Script | What it does | Needs |
|---|---|---|
| `demo_backup.py <out.zip> [preview-dir]` | Writes a real Roastbook backup zip (format 1, schema 4) holding the demo journal and its drawn bag photos | Python 3, Pillow, the DejaVu Serif and Lato fonts |
| `test_bags.py` | Writes the demo journal's bags and facts where the unit tests' reference pictures read them (`app/src/test/resources/bags`) | Python 3, Pillow, the same fonts |
| `readme_images.py [name.png ...]` | Rebuilds `docs/images/` (four phone shots, the tablet shot, the hero) from the reference pictures | Python 3, Pillow |
| `icon_gen.py app/src/main/res <out-dir>` | Writes the launcher icon's vector layers into `res/drawable` and a 512 px icon plus preview sheets into `<out-dir>` | Python 3, Pillow, CairoSVG |

With [uv](https://docs.astral.sh/uv/), no install is needed:

```sh
uv run --no-project --with pillow python tools/screenshots/demo_backup.py build/demo.zip
uv run --no-project --with pillow python tools/screenshots/readme_images.py
uv run --no-project --with pillow --with cairosvg python tools/screenshots/icon_gen.py app/src/main/res build/icon
```

`demo_backup.py` looks for its fonts under `/usr/share/fonts/truetype` (Debian and Ubuntu:
`fonts-dejavu-core`, `fonts-lato`). Set `ROASTBOOK_FONT_DIR` to look somewhere else.

## The app's screens

`readme_images.py` reads the reference pictures in `app/src/test/pictures/readme`. The unit tests
draw them from the same invented journal, so after a change to a screen run
`./gradlew :app:recordPictures`, look at what changed, and run `readme_images.py`.
