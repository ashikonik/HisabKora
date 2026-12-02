#!/usr/bin/env python3
"""
Generates `docs/sample-receipt.png` — the fixture the OCR tier-2 test reads.

The image is a synthetic receipt with a deliberately *unambiguous* layout:
one merchant line at the top, one ISO date, one "Grand Total" line, and
nothing else that could be mistaken for a number. That is deliberate — the
fixture exists to prove the recognition path end-to-end, and a receipt full
of ambiguous numbers would make the expected output a guess rather than a
pinned contract.

The expected parse is pinned in
`android/app/src/androidTest/.../OcrRecognitionTest.kt`:

    merchant     = "SHAWARMA HOUSE"
    amountMinor  = 39600          (396.00 taka)
    occurredAt   = 2026-07-12T00:00:00Z
    kind         = EXPENSE

Regenerate with:  python3 scripts/make-sample-receipt.py
"""

from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

REPO_ROOT = Path(__file__).resolve().parent.parent
OUTPUT = REPO_ROOT / "docs" / "sample-receipt.png"

MONO = "/usr/share/fonts/truetype/liberation/LiberationMono-Regular.ttf"
MONO_BOLD = "/usr/share/fonts/truetype/liberation/LiberationMono-Bold.ttf"

# The receipt's content. `Grand Total` is the highest-weighted keyword the
# parser knows, and the ISO date is the only format it reads without
# guessing — so both are pinned by construction, not by luck.
LINES = [
    ("SHAWARMA HOUSE", True),
    ("House 12, Road 5, Dhanmondi", False),
    ("Date: 2026-07-12", False),
    ("", False),
    ("Chicken Tikka x 2      300.00", False),
    ("Beef Kebab x 1          96.00", False),
    ("", False),
    ("Grand Total           396.00", True),
    ("", False),
    ("Thank you for shopping", False),
]


def main() -> None:
    width, height = 640, 800
    img = Image.new("RGB", (width, height), "white")
    draw = ImageDraw.Draw(img)

    regular = ImageFont.truetype(MONO, 26)
    bold = ImageFont.truetype(MONO_BOLD, 30)

    y = 60
    for text, is_bold in LINES:
        if text:
            font = bold if is_bold else regular
            # A faint grey shadow, as a thermal printer's faint banding
            # would produce. It must stay light enough that ML Kit reads
            # the glyphs as black-on-white rather than as texture.
            draw.text((41, y + 2), text, font=font, fill=(232, 232, 232))
            draw.text((40, y), text, font=font, fill=(20, 20, 20))
        y += 52 if is_bold else 44

    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    img.save(OUTPUT, "PNG")
    print(f"wrote {OUTPUT} ({width}x{height})")


if __name__ == "__main__":
    main()
