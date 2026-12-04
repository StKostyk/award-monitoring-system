"""Synthetic certificate pages for the kind word classifier of Feature 3.4 (story 3.4.10).

Draws pages with a decorative kind word (gold, outlined, shadowed, extruded, letter-spaced, in display and script
fonts) among the lines that compete with it on real certificates: large event titles, names in script, issuer
headers, emblems, ribbons, frames and patterned grounds, then degrades some like photos and scans. Each page's kind
and the box of its kind word go to labels.jsonl; a page without a kind word is labelled "other". The engine's own
band finder and features are applied afterwards by the ocr test KindFeatureDump, so the classifier learns from the
crops the engine will see.

    python ml/kind_pages.py fonts
    python ml/kind_pages.py render --count 3000 --workers 4 --out build/ml/kind-pages
    python ml/kind_pages.py pdf-pages --private D:/Secrets/awards
"""
from __future__ import annotations

import argparse
import hashlib
import io
import json
import math
import multiprocessing
import random
import sys
import urllib.request
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parent.parent
FONT_LIST = Path(__file__).resolve().parent / "kind-fonts.txt"
FONT_DIR = ROOT / "build" / "ml" / "kind-fonts"
EXTRA_FONTS = ROOT / "ocr" / "src" / "test" / "resources" / "fonts"

KINDS = ("грамота", "диплом", "подяка", "сертифікат", "посвідчення", "свідоцтво", "відзнака", "certificate",
         "diploma", "dyplom")
OTHER = "other"
OTHER_SHARE = 0.12
MODIFIERS = {"грамота": ("почесна", "похвальна"), "certificate": ("", ), "diploma": ("", )}
SCRIPT_FONTS = ("GreatVibes", "BadScript", "Caveat", "MarckScript", "Pacifico", "Lobster", "Marmelad", "Neucha")
BODY_FONTS = ("PT_Serif", "PT_Sans", "Lora", "Montserrat", "EBGaramond", "Cormorant", "Oswald", "NotoSerif",
              "NotoSans", "Alice", "Forum", "Ledger", "TenorSans")
EVENTS = ("ЧЕМПІОНАТ УКРАЇНИ", "КУБОК ПЕРЕМОГИ", "ЗОЛОТА ОСІНЬ", "МІЖНАРОДНИЙ ТУРНІР", "ОЛІМПІАДА З ФІЗИКИ",
          "ВСЕУКРАЇНСЬКИЙ КОНКУРС", "НАУКОВА КОНФЕРЕНЦІЯ", "INTERNATIONAL CONFERENCE", "WORLD CUP", "ЗИМОВІ СТРІЛИ",
          "СПАРТАКІАДА", "ФЕСТИВАЛЬ НАУКИ", "ДЕНЬ НЕЗАЛЕЖНОСТІ", "ЧЕРНІВЕЦЬКИЙ УНІВЕРСИТЕТ", "МІНІСТЕРСТВО ОСВІТИ",
          "НАГОРОДЖУЄТЬСЯ", "НАГОРОДЖУЄ", "IS AWARDED TO", "ВИСЛОВЛЮЄТЬСЯ", "ЗА І МІСЦЕ", "ПЕРЕМОЖЕЦЬ", "ЛАУРЕАТ",
          "УЧАСНИК", "UKRAINE", "УКРАЇНА", "ЧЕРНІВЦІ 2024", "PARTICIPANT", "WINNER", "STEM SCHOOL")
NAMES = ("Олена Шевчук", "Іваненку Петру", "Марії Коваль", "Богдану Костику", "Ользі Шубкіній", "Anna Nowak",
         "Kateryna Melnyk", "Стефан Костик", "Юлії Бондар", "Андрію Ткачуку", "Dmytro Savchuk")
HEADERS = ("Міністерство освіти і науки України", "Чернівецький національний університет імені Юрія Федьковича",
           "Управління з питань фізичної культури та спорту", "Федерація стрільби з лука України",
           "Чернівецька обласна державна адміністрація", "Department of Physics", "Громадська організація",
           "Факультет математики та інформатики", "Інститут фізико-технічних та комп'ютерних наук")
BODY = ("за активну участь у роботі конференції", "за високі досягнення у навчанні", "у змаганнях зі стрільби з лука",
        "за сумлінну працю та вагомий внесок", "for active participation in the conference",
        "у відкритій першості міста серед кадетів", "з нагоди Дня науки", "Ректор Р. Петришин", "м. Чернівці",
        "наказ № 125 від 12.03.2024", "Голова журі", "Директор інституту")
PAPERS = ((255, 255, 255), (250, 246, 232), (244, 238, 220), (236, 242, 250), (245, 245, 245), (252, 240, 230),
          (230, 238, 230))
INKS = ((20, 20, 20), (120, 20, 20), (20, 40, 110), (30, 90, 40), (90, 60, 20))
GOLDS = ((191, 145, 40), (212, 175, 55), (170, 120, 30), (230, 190, 90))


def fonts(_: argparse.Namespace) -> int:
    """Downloads the pinned fonts and checks their digests."""
    FONT_DIR.mkdir(parents=True, exist_ok=True)
    for line in FONT_LIST.read_text(encoding="utf-8").splitlines():
        if not line.strip() or line.startswith("#"):
            continue
        digest, name, url = line.split()
        target = FONT_DIR / name
        if not target.exists() or hashlib.sha256(target.read_bytes()).hexdigest() != digest:
            data = urllib.request.urlopen(url, timeout=60).read()  # noqa: S310 - pinned https sources
            if hashlib.sha256(data).hexdigest() != digest:
                raise ValueError(f"digest mismatch: {name}")
            target.write_bytes(data)
    print(f"fonts: {len(list(FONT_DIR.glob('*.ttf')))} in {FONT_DIR}")
    return 0


def font_files() -> list[Path]:
    files = sorted(FONT_DIR.glob("*.ttf")) + sorted(EXTRA_FONTS.glob("*.ttf"))
    if not files:
        raise SystemExit("no fonts; run: python ml/kind_pages.py fonts")
    return files


def pick(files: list[Path], stems: tuple[str, ...], rng: random.Random) -> Path:
    chosen = [f for f in files if f.stem.split("-")[0].split("[")[0] in stems]
    return rng.choice(chosen or files)


def load(path: Path, size: int) -> ImageFont.FreeTypeFont:
    return ImageFont.truetype(str(path), max(8, size))


def styled_case(word: str, rng: random.Random) -> str:
    roll = rng.random()
    return word.upper() if roll < 0.7 else word.capitalize() if roll < 0.95 else word


def spaced(text: str, rng: random.Random) -> str:
    return " ".join(text) if rng.random() < 0.12 and len(text) <= 11 else text


def fit_font(path: Path, text: str, height: int, max_width: int) -> ImageFont.FreeTypeFont:
    font = load(path, height)
    while font.size > 10:
        left, top, right, bottom = font.getbbox(text)
        if right - left <= max_width:
            return font
        font = load(path, int(font.size * 0.9))
    return font


def ground(size: tuple[int, int], rng: random.Random) -> Image.Image:
    width, height = size
    paper = rng.choice(PAPERS)
    page = Image.new("RGB", size, paper)
    draw = ImageDraw.Draw(page)
    if rng.random() < 0.4:
        top = tuple(max(0, c - rng.randint(0, 40)) for c in paper)
        for y in range(height):
            t = y / height
            draw.line([(0, y), (width, y)], fill=tuple(int(a * (1 - t) + b * t) for a, b in zip(top, paper)))
    if rng.random() < 0.45:
        shade = tuple(max(0, c - rng.randint(15, 45)) for c in paper)
        step = rng.randint(6, 18)
        amplitude = rng.randint(5, 40)
        for y in range(0, height, step):
            points = [(x, y + amplitude * math.sin(x / rng.uniform(20, 80))) for x in range(0, width, 8)]
            draw.line(points, fill=shade, width=1)
    if rng.random() < 0.3:
        shade = tuple(max(0, c - rng.randint(20, 60)) for c in paper)
        for _ in range(rng.randint(3, 12)):
            r = rng.randint(width // 10, width // 2)
            cx, cy = rng.randint(0, width), rng.randint(0, height)
            draw.ellipse([cx - r, cy - r, cx + r, cy + r], outline=shade, width=rng.randint(1, 4))
    return page


def frame(page: Image.Image, rng: random.Random) -> int:
    width, height = page.size
    draw = ImageDraw.Draw(page)
    margin = int(min(width, height) * rng.uniform(0.02, 0.06))
    colour = rng.choice(GOLDS + INKS)
    roll = rng.random()
    if roll < 0.45:
        for i in range(rng.randint(1, 4)):
            inset = margin + i * rng.randint(4, 12)
            draw.rectangle([inset, inset, width - inset, height - inset], outline=colour, width=rng.randint(1, 8))
    elif roll < 0.75:
        size = int(min(width, height) * rng.uniform(0.035, 0.06))
        shape = rng.choice(("ellipse", "rectangle", "star"))
        for x in range(margin, width - margin - size, int(size * 1.3)):
            for y in (margin, height - margin - size):
                icon(draw, shape, x, y, size, colour)
        for y in range(margin, height - margin - size, int(size * 1.3)):
            for x in (margin, width - margin - size):
                icon(draw, shape, x, y, size, colour)
        margin += size
    return margin


def icon(draw: ImageDraw.ImageDraw, shape: str, x: int, y: int, size: int, colour: tuple[int, int, int]) -> None:
    if shape == "ellipse":
        draw.ellipse([x, y, x + size, y + size], outline=colour, width=max(1, size // 8))
    elif shape == "rectangle":
        draw.rectangle([x, y, x + size, y + size], outline=colour, width=max(1, size // 8))
        draw.line([x, y + size, x + size, y], fill=colour, width=max(1, size // 10))
    else:
        c = size / 2
        points = [(x + c + c * math.cos(a * math.pi / 5 - math.pi / 2) * (1 if a % 2 == 0 else 0.45),
                   y + c + c * math.sin(a * math.pi / 5 - math.pi / 2) * (1 if a % 2 == 0 else 0.45))
                  for a in range(10)]
        draw.polygon(points, fill=colour)


def emblem(page: Image.Image, box: tuple[int, int, int, int], rng: random.Random) -> None:
    draw = ImageDraw.Draw(page)
    left, top, right, bottom = box
    colour = rng.choice(GOLDS + INKS + ((40, 80, 160),))
    roll = rng.random()
    if roll < 0.35:
        cx = (left + right) / 2
        draw.polygon([(left, top), (right, top), (right, top + (bottom - top) * 0.6), (cx, bottom),
                      (left, top + (bottom - top) * 0.6)], fill=colour)
        inner = tuple(min(255, c + 120) for c in colour)
        draw.line([(cx, top + 6), (cx, bottom - 10)], fill=inner, width=max(2, (right - left) // 10))
    elif roll < 0.7:
        draw.ellipse(box, outline=colour, width=max(2, (right - left) // 14))
        draw.ellipse([left + (right - left) // 5, top + (bottom - top) // 5, right - (right - left) // 5,
                      bottom - (bottom - top) // 5], fill=colour)
    else:
        mid = (top + bottom) / 2
        points = [(x, mid + (bottom - top) / 3 * math.sin((x - left) / (right - left) * 2 * math.pi))
                  for x in range(left, right, 4)]
        draw.line(points, fill=colour, width=max(4, (bottom - top) // 3))


def paint_word(page: Image.Image, text: str, font: ImageFont.FreeTypeFont, xy: tuple[int, int],
               rng: random.Random) -> tuple[int, int, int, int]:
    draw = ImageDraw.Draw(page)
    x, y = xy
    style = rng.random()
    fill = rng.choice(GOLDS) if rng.random() < 0.45 else rng.choice(INKS)
    stroke = max(1, font.size // rng.randint(14, 30))
    dark = tuple(max(0, c - 90) for c in fill)
    boxes = []
    if style < 0.2:
        depth = max(2, font.size // 18)
        for d in range(depth, 0, -1):
            draw.text((x + d, y + d), text, font=font, fill=dark)
            boxes.append(draw.textbbox((x + d, y + d), text, font=font))
    elif style < 0.4:
        offset = max(2, font.size // 16)
        shadow = (120, 120, 120) if rng.random() < 0.5 else dark
        draw.text((x + offset, y + offset), text, font=font, fill=shadow)
        boxes.append(draw.textbbox((x + offset, y + offset), text, font=font))
    if 0.4 <= style < 0.52:
        paper = page.getpixel((max(0, x - 2), max(0, y - 2)))
        draw.text((x, y), text, font=font, fill=paper, stroke_width=stroke, stroke_fill=fill)
        boxes.append(draw.textbbox((x, y), text, font=font, stroke_width=stroke))
    elif 0.52 <= style < 0.75:
        draw.text((x, y), text, font=font, fill=fill, stroke_width=stroke, stroke_fill=dark)
        boxes.append(draw.textbbox((x, y), text, font=font, stroke_width=stroke))
    elif style >= 0.75 and rng.random() < 0.5:
        mask = Image.new("L", page.size, 0)
        ImageDraw.Draw(mask).text((x, y), text, font=font, fill=255)
        light = tuple(min(255, c + 60) for c in fill)
        gradient = Image.new("RGB", page.size, fill)
        gdraw = ImageDraw.Draw(gradient)
        top, bottom = draw.textbbox((x, y), text, font=font)[1::2]
        for row in range(top, bottom):
            t = (row - top) / max(1, bottom - top)
            gdraw.line([(0, row), (page.width, row)], fill=tuple(int(a * (1 - t) + b * t) for a, b in zip(light, dark)))
        page.paste(gradient, (0, 0), mask)
        boxes.append(draw.textbbox((x, y), text, font=font))
    else:
        draw.text((x, y), text, font=font, fill=fill)
        boxes.append(draw.textbbox((x, y), text, font=font))
    return (min(b[0] for b in boxes), min(b[1] for b in boxes), max(b[2] for b in boxes), max(b[3] for b in boxes))


def line(page: Image.Image, text: str, font: ImageFont.FreeTypeFont, y: int, rng: random.Random,
         colour: tuple[int, int, int] | None = None) -> int:
    draw = ImageDraw.Draw(page)
    left, top, right, bottom = draw.textbbox((0, 0), text, font=font)
    x = (page.width - (right - left)) // 2 if rng.random() < 0.8 else int(page.width * rng.uniform(0.08, 0.3))
    draw.text((x - left, y - top), text, font=font, fill=colour or rng.choice(INKS))
    return y + (bottom - top)


def degrade(page: Image.Image, rng: random.Random) -> Image.Image:
    roll = rng.random()
    if roll < 0.35:
        width, height = page.size
        light = Image.new("L", page.size)
        ldraw = ImageDraw.Draw(light)
        cx, cy = rng.uniform(0, width), rng.uniform(0, height)
        reach = math.hypot(width, height)
        for r in range(int(reach), 0, -int(reach / 40)):
            ldraw.ellipse([cx - r, cy - r, cx + r, cy + r], fill=int(255 - 110 * r / reach))
        page = Image.composite(page, Image.new("RGB", page.size, (0, 0, 0)), light)
    if rng.random() < 0.5:
        page = page.filter(ImageFilter.GaussianBlur(rng.uniform(0.3, 1.6)))
    if rng.random() < 0.3:
        scale = rng.uniform(0.4, 0.8)
        small = page.resize((int(page.width * scale), int(page.height * scale)))
        page = small.resize(page.size)
    if rng.random() < 0.4:
        noise = Image.effect_noise(page.size, rng.uniform(8, 30)).convert("RGB")
        page = Image.blend(page, noise, rng.uniform(0.05, 0.15))
    return page


def render_page(files: list[Path], rng: random.Random) -> tuple[Image.Image, str, list[int] | None]:
    portrait = rng.random() < 0.7
    long_side = rng.randint(1400, 2600)
    size = (int(long_side / 1.414), long_side) if portrait else (long_side, int(long_side / 1.414))
    page = ground(size, rng)
    width, height = size
    margin = frame(page, rng) if rng.random() < 0.75 else int(width * 0.04)
    kind = OTHER if rng.random() < OTHER_SHARE else rng.choice(KINDS)
    y = margin + int(height * rng.uniform(0.01, 0.05))
    if rng.random() < 0.5:
        side = int(height * rng.uniform(0.06, 0.12))
        x = (width - side) // 2 if rng.random() < 0.6 else rng.choice((margin + 10, width - margin - side - 10))
        emblem(page, (x, y, x + side, y + side), rng)
        y += side + int(height * 0.01)
    body_font = pick(files, BODY_FONTS, rng)
    for _ in range(rng.choice((0, 1, 1, 2, 3))):
        y = line(page, rng.choice(HEADERS), fit_font(body_font, "x", int(height * rng.uniform(0.014, 0.024)),
                                                      width - 2 * margin), y, rng) + int(height * 0.008)
    if rng.random() < 0.25:
        event = styled_case(rng.choice(EVENTS), rng)
        font = fit_font(rng.choice(files), event, int(height * rng.uniform(0.03, 0.08)), int((width - 2 * margin) * 0.9))
        y = line(page, event, font, y, rng) + int(height * 0.015)
    box = None
    if kind != OTHER:
        modifier = rng.choice(MODIFIERS.get(kind, ("",)))
        if modifier and rng.random() < 0.3:
            font = fit_font(rng.choice(files), modifier.upper(), int(height * rng.uniform(0.025, 0.05)), width // 2)
            y = line(page, modifier.upper(), font, y, rng) + int(height * 0.005)
        word = spaced(styled_case(kind, rng), rng)
        font = fit_font(rng.choice(files), word, int(height * rng.uniform(0.05, 0.14)),
                        int((width - 2 * margin) * rng.uniform(0.5, 0.9)))
        draw = ImageDraw.Draw(page)
        left, top, right, bottom = draw.textbbox((0, 0), word, font=font)
        x = (width - (right - left)) // 2 - left if rng.random() < 0.85 else margin + int(width * 0.05) - left
        box = list(paint_word(page, word, font, (x, y - top), rng))
        y = box[3] + int(height * rng.uniform(0.01, 0.04))
    if rng.random() < 0.6:
        event = styled_case(rng.choice(EVENTS), rng)
        font = fit_font(rng.choice(files), event, int(height * rng.uniform(0.02, 0.06)), int((width - 2 * margin) * 0.9))
        y = line(page, event, font, y, rng) + int(height * 0.012)
    if rng.random() < 0.7:
        name = rng.choice(NAMES)
        font = fit_font(pick(files, SCRIPT_FONTS, rng), name, int(height * rng.uniform(0.025, 0.07)),
                        int((width - 2 * margin) * 0.85))
        y = line(page, name, font, y, rng) + int(height * 0.012)
    body = fit_font(body_font, "x", int(height * rng.uniform(0.013, 0.02)), width)
    while y < height - margin - int(height * 0.08):
        y = line(page, rng.choice(BODY), body, y, rng, (30, 30, 30)) + int(height * rng.uniform(0.006, 0.02))
    return degrade(page, rng), kind, box


def render_one(job: tuple[int, int, str]) -> dict:
    """Renders page number i with its own seed, so a page is the same whatever the order or the worker count."""
    i, seed, out = job
    rng = random.Random(seed * 100_003 + i)
    page, kind, box = render_page(font_files(), rng)
    name = f"page-{i:05d}." + ("jpg" if rng.random() < 0.6 else "png")
    buffer = io.BytesIO()
    if name.endswith(".jpg"):
        page.save(buffer, "JPEG", quality=rng.randint(45, 92))
    else:
        page.convert("L" if rng.random() < 0.3 else "RGB").save(buffer, "PNG")
    (Path(out) / name).write_bytes(buffer.getvalue())
    return {"file": name, "kind": kind, "box": box}


def render(args: argparse.Namespace) -> int:
    font_files()
    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    jobs = [(i, args.seed, str(out)) for i in range(args.count)]
    with multiprocessing.Pool(args.workers) as pool:
        labels = pool.map(render_one, jobs, chunksize=8)
    with (out / "labels.jsonl").open("w", encoding="utf-8") as handle:
        for label in labels:
            handle.write(json.dumps(label, ensure_ascii=False) + "\n")
    print(f"pages: {args.count} in {out}")
    return 0


def pdf_pages(args: argparse.Namespace) -> int:
    """Renders the first page of every real PDF at 300 DPI in gray, as the engine does, into <dir>/ml/kind-pdf."""
    import pypdfium2 as pdfium

    root = Path(args.private)
    out = root / "ml" / "kind-pdf"
    count = 0
    for pdf in sorted(root.glob("P*/*.pdf")):
        document = pdfium.PdfDocument(str(pdf))
        image = document[0].render(scale=300 / 72, grayscale=True).to_pil()
        target = out / pdf.parent.name / (pdf.name + ".png")
        target.parent.mkdir(parents=True, exist_ok=True)
        image.save(target)
        document.close()
        count += 1
    print(f"rendered {count} PDF pages into {out}")
    return 0


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    commands = parser.add_subparsers(dest="command", required=True)
    commands.add_parser("fonts").set_defaults(run=fonts)
    pages = commands.add_parser("render")
    pages.add_argument("--count", type=int, default=4000)
    pages.add_argument("--out", default=str(ROOT / "build" / "ml" / "kind-pages"))
    pages.add_argument("--seed", type=int, default=3410)
    pages.add_argument("--workers", type=int, default=4)
    pages.set_defaults(run=render)
    pdfs = commands.add_parser("pdf-pages")
    pdfs.add_argument("--private", required=True)
    pdfs.set_defaults(run=pdf_pages)
    args = parser.parse_args(argv)
    return args.run(args)


if __name__ == "__main__":
    sys.exit(main())
