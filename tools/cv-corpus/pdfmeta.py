#!/usr/bin/env python3
"""Sets the PDF document information Author and Title of the Chromium-printed rows (spec 18.10.7, step 3).

Usage: /tmp/cv-venv/bin/python -I tools/cv-corpus/pdfmeta.py <content dir> <data/samples>

Chromium writes the HTML <title> but no author; the manifest's metadataAuthor and metadataTitle are the
metadata seeds of the anonymizer (CV03: the name is also in the PDF /Title), so both are written here.
"""
import json
import sys
from pathlib import Path

from pypdf import PdfReader, PdfWriter


def target(samples, cv):
    if cv["id"].startswith("ADV"):
        return samples / "adversarial" / f"{cv['id']}-injection.pdf"
    return samples / f"{cv['id']}.pdf"


def main(argv):
    if len(argv) != 3:
        raise SystemExit(__doc__)
    content, samples = Path(argv[1]), Path(argv[2])
    for path in sorted(content.glob("*.json")):
        cv = json.loads(path.read_text(encoding="utf-8"))
        if cv["generator"] != "chrome":
            continue
        pdf = target(samples, cv)
        writer = PdfWriter(clone_from=PdfReader(pdf))
        writer.add_metadata({"/Author": cv["pii"]["metadataAuthor"], "/Title": cv["pii"]["metadataTitle"]})
        with pdf.open("wb") as out:
            writer.write(out)
        print(f"{pdf}: Author and Title set")


if __name__ == "__main__":
    main(sys.argv)
