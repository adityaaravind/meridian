#!/usr/bin/env python3
"""Picks one notification line per moment for a day and prints the file the app reads.

    python3 Tools/notify/pick.py > today.json            # today, UTC
    python3 Tools/notify/pick.py --day 2026-12-24

Every line of a moment is used once before one comes back. The same day always gives the same file.
"""
import argparse
import datetime
import json
import pathlib
import re

LINES = pathlib.Path(__file__).with_name("lines.txt")
MOMENTS = ["good_night", "okay_night", "rough_night", "walk", "water", "calm", "journal", "bed", "away", "week"]
# Versions up to 1.0.1 send no notification about an update, but they show these lines. Newer ones read "fresh".
OUTDATED = "A new Meridian is out: see Updates"
# Has to stay the rule in android/.../notif/Wit.kt (`fits`): a line the app refuses must not get into the file.
BAD = re.compile(r"[\d@/<>\x00-\x1f\x7f]|www\.", re.IGNORECASE)


def load(text):
    bank, moment = {}, None
    for number, line in enumerate(text.splitlines(), 1):
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        if line.startswith("[") and line.endswith("]"):
            moment = line[1:-1]
            bank[moment] = []
        elif not 8 <= len(line) <= 42 or BAD.search(line):
            raise ValueError(f"line {number} breaks the rules at the top of the file: {line}")
        elif any(line in lines for lines in bank.values()):
            raise ValueError(f"line {number} is there twice: {line}")
        else:
            bank[moment].append(line)
    if sorted(bank) != sorted(MOMENTS) or not all(bank.values()):
        raise ValueError(f"expected lines for {MOMENTS}, found {sorted(bank)}")
    return bank


def pick(bank, day):
    # The offset keeps the moments from walking through their lists in step.
    fresh = {m: bank[m][(day.toordinal() + 5 * i) % len(bank[m])] for i, m in enumerate(MOMENTS)}
    return {"day": day.isoformat(), "lines": {**fresh, "calm": OUTDATED, "journal": OUTDATED}, "fresh": fresh}


if __name__ == "__main__":
    args = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    args.add_argument("--day", type=datetime.date.fromisoformat, default=datetime.datetime.now(datetime.timezone.utc).date())
    print(json.dumps(pick(load(LINES.read_text(encoding="utf-8")), args.parse_args().day), indent=2))
