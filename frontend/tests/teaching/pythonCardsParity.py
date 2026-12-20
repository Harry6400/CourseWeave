"""Offline check of the fixed classroom examples. Python 3.10+, NumPy and pandas.

Run from frontend with python -I -B -X utf8 tests/teaching/pythonCardsParity.py.
No inputs, uploaded resources, network requests or application runtime are used.
"""

import hashlib
import json
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory


CARD_FILE = Path(__file__).resolve().parents[2] / "src/teaching/graph/pythonCards.json"
# Only renew this digest after reviewing every changed example and its imports.
# Hash the exact ordered topic/code pairs. Changing expected answers never unlocks new code.
REVIEWED = "772a998220c48cdbc0b2765e8f7831ac18af53fe695305f92a3ab38e313a652f"
FIELDS = {"topic", "code", "question", "result", "why", "transfer"}


def reviewed_cards():
    cards = json.loads(CARD_FILE.read_text(encoding="utf-8"))
    if len(cards) != 112 or len({card["topic"] for card in cards}) != len(cards):
        raise ValueError("Expected one unique card for each of the 112 Python leaf topics.")
    if any(set(card) != FIELDS or not all(isinstance(v, str) and v.strip()
                                         for v in card.values()) for card in cards):
        raise ValueError("Every card must have six non-empty text fields.")

    reviewed = [(card["topic"], card["code"]) for card in cards]
    content = json.dumps(reviewed, ensure_ascii=False).encode("utf-8")
    if hashlib.sha256(content).hexdigest() != REVIEWED:
        raise ValueError("Unreviewed classroom code. Review topic names and code before running.")
    return cards


def check_cards():
    if len(sys.argv) != 1:
        raise SystemExit("This check takes no arguments.")
    cards = reviewed_cards()
    failures = []
    with TemporaryDirectory(prefix="python-card-check-") as empty_dir:
        for index, card in enumerate(cards, start=1):
            # Match the import displayed by ClassroomPath. NumPy examples include their own import.
            code = card["code"]
            if "pd." in code:
                code = "import pandas as pd\n" + code
            process = subprocess.run(
                [sys.executable, "-I", "-B", "-X", "utf8", "-c", code],
                cwd=empty_dir,
                stdin=subprocess.DEVNULL,
                capture_output=True,
                text=True,
                encoding="utf-8",
                timeout=30,
            )
            if process.returncode or process.stdout != card["result"] + "\n":
                failures.append(
                    f"Card {index} {card['topic']} expected {card['result']!r}, "
                    f"got {process.stdout!r}\n{process.stderr}"
                )

    if failures:
        raise SystemExit("\n".join(failures))
    print(f"{len(cards)} verified predictions, including the original 12 Python cards.")


if __name__ == "__main__":
    check_cards()
