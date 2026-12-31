"""Fails (exit 1) when the bottom rows of a screenshot are bright.

Used on dark-mode screenshots: a light strip at the bottom means the window background
(or the navigation bar colour) does not follow the night theme.

Usage: python3 -I pixel_check.py MAX_MEAN_LUMA ROWS IMAGE [IMAGE ...]
"""
import sys

from PIL import Image


def bottom_mean(path, rows):
    img = Image.open(path).convert("L")
    w, h = img.size
    band = img.crop((0, max(0, h - rows), w, h))
    data = list(band.getdata())
    return sum(data) / max(1, len(data))


def main(argv):
    limit = float(argv[1])
    rows = int(argv[2])
    failed = False
    for path in argv[3:]:
        mean = bottom_mean(path, rows)
        ok = mean <= limit
        print(f"{'ok  ' if ok else 'BRIGHT'} {path} bottom {rows} rows mean luma {mean:.1f} (limit {limit})")
        failed = failed or not ok
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
