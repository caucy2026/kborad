"""Check compositor hints against independently observed key-face coordinates.

This only detects a graphics-level failure: no overlay hint covering a key is
necessary but *not sufficient* to prove that a real user can see/tap that key.
Use a single settled, identity-transformed H730 overlay layer, not an IME dump.
"""
import argparse
from pathlib import Path
import re


def check_points(dump, points):
    headers = list(re.finditer(r"(?m)^\s*(?:>\s*)?\* Layer [^\n]*", dump))
    targets = [i for i, h in enumerate(headers) if re.search(r"\(KBoardPhysicalKeyboard#\d+\)", h[0])]
    if not points or len(targets) != 1:
        raise ValueError("Missing key points or no unique KBoardPhysicalKeyboard layer")
    i = targets[0]
    block = dump[headers[i].end():headers[i+1].start() if i+1 < len(headers) else len(dump)]
    hint = re.search(r"(?m)^\s*Region transparentRegionHint \([^\n]*count=(\d+)\)\s*$", block)
    if not hint:
        raise ValueError("No explicit transparentRegionHint (unobservable)")
    rows = []
    for line in block[hint.end():].lstrip("\r\n").splitlines():
        rect = re.fullmatch(r"\s*\[\s*(-?\d+),\s*(-?\d+),\s*(-?\d+),\s*(-?\d+)\s*\]\s*", line)
        if not rect:
            break
        rows.append(tuple(map(int, rect.groups())))
    if len(rows) != int(hint[1]):
        raise ValueError("Incomplete transparentRegionHint")
    for x, y in points:
        if any(l <= x < r and t <= y < b for l,t,r,b in rows):
            raise ValueError(f"Visible key ({x}, {y}) is marked transparent")
    return len(rows)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("dump", type=Path)
    parser.add_argument("--point", nargs=2, type=int, action="append", required=True, metavar=("X","Y"))
    args = parser.parse_args()
    try:
        n = check_points(args.dump.read_text(encoding="utf-8-sig"), args.point)
    except ValueError as exc:
        parser.exit(1, f"{exc}\n")
    print(f"No declared-transparent rectangle covers the checked points ({n} hint rectangles).")
