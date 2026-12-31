"""Build side-by-side images (reference left, our screenshot right) and print a rough difference score.

Usage: python3 compare.py SHOTS_DIR REFS_DIR OUT_DIR
Run with -I so that no local module can shadow Pillow.
"""
import os
import sys

from PIL import Image, ImageChops, ImageStat

PAIRS = [
    ("1-alarm.png", "1-alarm.jpg"),
    ("2-world-clock.png", "2-world-clock.jpg"),
    ("3-stopwatch.png", "3-stopwatch.jpg"),
    ("4-timer.png", "4-timer.jpg"),
    ("5-add-alarm.png", "5-add-alarm.jpg"),
]
HEIGHT = 1200


def scale(img, height):
    w = round(img.width * height / img.height)
    return img.convert("RGB").resize((w, height))


def main(shots, refs, out):
    os.makedirs(out, exist_ok=True)
    for ours_name, ref_name in PAIRS:
        ours_path = os.path.join(shots, ours_name)
        ref_path = os.path.join(refs, ref_name)
        if not (os.path.exists(ours_path) and os.path.exists(ref_path)):
            print("skip", ours_name)
            continue
        ours = scale(Image.open(ours_path), HEIGHT)
        ref = scale(Image.open(ref_path), HEIGHT)
        small_ours = ours.resize((256, HEIGHT // 4))
        small_ref = ref.resize((256, HEIGHT // 4))
        diff = ImageStat.Stat(ImageChops.difference(small_ours, small_ref)).mean
        score = sum(diff) / 3
        canvas = Image.new("RGB", (ref.width + ours.width + 20, HEIGHT), (120, 120, 120))
        canvas.paste(ref, (0, 0))
        canvas.paste(ours, (ref.width + 20, 0))
        target = os.path.join(out, "compare-" + ours_name)
        canvas.save(target)
        print(f"{ours_name}: mean difference {score:.1f}/255 -> {target}")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2], sys.argv[3])
