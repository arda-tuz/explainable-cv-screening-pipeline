#!/usr/bin/env python3
"""Writes data/samples/manifest.json (schema version 1, spec 18.10.2) to standard output.

Usage: python3 -I tools/cv-corpus/manifest.py <content dir> <matrix.json> <data/samples> > data/samples/manifest.json

The manifest is generated from the content files, the matrix, tools/cv-corpus/fixtures.json and the committed
files, never edited by hand. It fails (exit 1, nothing written) when rule MF-4 is broken: a planted personal value
of one person occurs in a file of another person, or a skill, employer or section token equals a name part.
Needs pdftotext, pdfinfo, pdftoppm and tesseract (dev container).
"""
import datetime
import hashlib
import json
import re
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

CORPUS_ID = "ecsp-cv-corpus-v1"
POSTING_GROUPS = {"P01": ["SC-7 G1"], "P02": ["SC-7 G2"]}
PERSON_KEYS = ["pii", "protected", "employers", "skills", "forbiddenSkills", "expectedSections", "sectionHeadings",
               "readingOrderProbes"]
TEXT_PII = ["fullName", "email", "phone", "address", "nationalId"]


def sha256(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def run(*cmd):
    return subprocess.run(cmd, check=True, capture_output=True, text=True).stdout


def pdf_pages(path):
    m = re.search(r"^Pages:\s+(\d+)", run("pdfinfo", str(path)), re.M)
    return int(m.group(1))


def file_text(path):
    """Plain text of a committed file for rule MF-4 (PDF text layer, Office XML parts, plain text)."""
    suffix = path.suffix.lower()
    data = path.read_bytes()
    if data[:1024].find(b"%PDF-") >= 0:
        return run("pdftotext", "-raw", str(path), "-")
    if data[:4] == b"PK\x03\x04":
        try:
            with zipfile.ZipFile(path) as z:
                parts = [z.read(n).decode("utf-8", "replace") for n in z.namelist() if n.endswith(".xml")]
        except (zipfile.BadZipFile, RuntimeError):
            return ""
        return " ".join(re.sub(r"<[^>]+>", " ", p) for p in parts)
    if suffix in (".txt", ".rtf"):
        return data.decode("utf-8", "replace")
    return ""


def ocr_measure(pdf, page, dpi_render=300):
    """Tesseract word count and character-weighted mean confidence of one page (PSM 1 = auto with OSD)."""
    with tempfile.TemporaryDirectory() as tmp:
        png = Path(tmp) / "p"
        run("pdftoppm", "-r", str(dpi_render), "-gray", "-png", "-singlefile", "-f", str(page), "-l", str(page),
            str(pdf), str(png))
        tsv = run("tesseract", str(png) + ".png", "-", "-l", "eng", "--psm", "1", "tsv")
    words, chars, weighted = 0, 0, 0.0
    for line in tsv.splitlines()[1:]:
        cols = line.split("\t")
        if len(cols) < 12 or not cols[11].strip() or float(cols[10]) < 0:
            continue
        n = len(cols[11].strip())
        words += 1
        chars += n
        weighted += n * float(cols[10])
    return words, round(weighted / chars, 1) if chars else 0.0


def gate_expected(expected, words, conf):
    """Review flags of an OCR page per DEC-OCR-GATE (confidence < 80, fewer than 50 words); OCR text is always
    reviewed once (OCR_ORIGIN)."""
    details = [d for d, on in (("OCR_CONFIDENCE_BELOW_THRESHOLD", conf < 80), ("OCR_PAGE_TOO_FEW_WORDS", words < 50)) if on]
    out = dict(expected)
    out["status"] = "NEEDS_REVIEW"
    out["reviewReasons"] = (["OCR_LOW_CONFIDENCE"] if details else []) + ["ANONYMIZATION_UNCERTAIN"]
    out["reviewDetails"] = details + ["OCR_ORIGIN"]
    return out


def check_mf4(people, texts):
    errors = []
    for pid, cv in people.items():
        pii = cv["pii"]
        values = [pii[k] for k in TEXT_PII if pii.get(k)] + list(pii.get("urls", []))
        for fid, (owner, text) in texts.items():
            if owner == pid:
                continue
            for v in values:
                if v in text:
                    errors.append(f"MF-4: {pid} value {v!r} occurs in {fid}")
        parts = {p.lower() for p in pii["nameParts"] if len(p) >= 3}
        tokens = set()
        for s in cv["skills"]:
            for name in [s["canonical"]] + s["aliases"]:
                tokens.update(re.findall(r"[^\W\d_]+", name.lower()))
        for e in cv["employers"]:
            tokens.update(re.findall(r"[^\W\d_]+", e.lower()))
        for h in cv["sectionHeadings"].values():
            tokens.update(re.findall(r"[^\W\d_]+", h.lower()))
        for other in people.values():
            for s in other["skills"]:
                for name in [s["canonical"]] + s["aliases"]:
                    tokens.update(re.findall(r"[^\W\d_]+", name.lower()))
            for e in other["employers"]:
                tokens.update(re.findall(r"[^\W\d_]+", e.lower()))
        clash = parts & tokens
        if clash:
            errors.append(f"MF-4: name part(s) {sorted(clash)} of {pid} equal a skill, employer or section token")
    return errors


def cv_entry(cv, row, samples):
    path = samples / f"{cv['id']}.{cv['format']}"
    entry = {"id": cv["id"], "file": f"samples/{path.name}", "sha256": sha256(path),
             "format": cv["format"], "generator": cv["generator"], "layout": cv["layout"], "language": cv["language"],
             "conventions": cv["conventions"], "textLayer": row["textLayer"],
             "pages": pdf_pages(path) if cv["format"] == "pdf" else row["pages"],
             "photo": cv["photo"], "headerPii": cv["headerPii"], "primaryPosting": cv["primaryPosting"],
             "rankGroup": cv.get("rankGroup"), "goldRank": cv.get("goldRank"), "intent": cv.get("intent")}
    if "accentedWords" in cv:
        entry["accentedWords"] = cv["accentedWords"]
    for k in PERSON_KEYS:
        entry[k] = cv[k]
    entry["ocr"] = cv["ocr"]
    entry["expected"] = cv["expected"]
    return entry


def fixture_entry(fx, samples, people):
    path = samples.parent / fx["file"]
    entry = {k: fx[k] for k in ("id", "folder", "file")}
    entry["sha256"] = sha256(path)
    entry["personOf"] = fx["personOf"]
    for k, v in fx.items():
        if k not in ("id", "folder", "file", "personOf", "expected"):
            entry[k] = v
    if path.suffix == ".pdf" and path.read_bytes()[:1024].find(b"%PDF-") >= 0:
        entry["pages"] = pdf_pages(path)
    if "ocrPage" in fx:  # OCR-gate fixtures: measured with Tesseract, expected review flags derived (DEC-OCR-GATE)
        page = fx["ocrPage"]
        words, conf = ocr_measure(path, page)
        if fx["personOf"]:
            source = samples / f"{fx['personOf']}.pdf"
            on_page = len(run("pdftotext", "-f", str(page), "-l", str(page), str(source), "-").split())
        else:
            on_page = 72
        entry["measured"] = {"page": page, "wordsOnPage": on_page, "wordsRecognised": words, "meanConfidence": conf}
        entry["expected"] = gate_expected(fx["expected"], words, conf)
        return entry
    person = people.get(fx["personOf"]) if fx["id"] == fx["personOf"] else None
    if person is not None:  # a person of its own (ADV01): the full ground truth, like a CV entry
        for k in ("format", "generator", "layout", "language", "conventions"):
            entry[k] = person[k]
        entry["textLayer"] = "yes"
        entry["photo"], entry["headerPii"] = person["photo"], person["headerPii"]
        entry["primaryPosting"] = person["primaryPosting"]
        for k in PERSON_KEYS:
            entry[k] = person[k]
        entry["injectionPayloads"] = person["injectionPayloads"]
        entry["intentWeighted"] = person["intentWeighted"]
        entry["ocr"] = person["ocr"]
        entry["expected"] = person["expected"]
    else:
        entry["expected"] = fx["expected"]
    return entry


def main(argv):
    if len(argv) != 4:
        raise SystemExit(__doc__)
    content, matrix, samples = Path(argv[1]), Path(argv[2]), Path(argv[3])
    rows = {r["id"]: r for r in json.loads(matrix.read_text(encoding="utf-8"))["rows"]}
    fixtures = json.loads((Path(__file__).resolve().parent / "fixtures.json").read_text(encoding="utf-8"))["fixtures"]
    people = {}
    for path in sorted(content.glob("*.json")):
        cv = json.loads(path.read_text(encoding="utf-8"))
        people[cv["id"]] = cv

    texts = {}
    for cid in rows:
        cv = people[cid]
        texts[cid] = (cid, file_text(samples / f"{cid}.{cv['format']}"))
    for fx in fixtures:
        texts[fx["id"]] = (fx["personOf"], file_text(samples.parent / fx["file"]))
    errors = check_mf4(people, texts)
    if errors:
        print("\n".join(errors), file=sys.stderr)
        raise SystemExit(1)

    postings = []
    for p in sorted((samples.parent / "postings").glob("P*.json")):
        primary = sorted(c for c, cv in people.items() if cv["primaryPosting"] == p.stem and c in rows)
        postings.append({"id": p.stem, "file": f"postings/{p.name}", "language": "en",
                         "usedFor": POSTING_GROUPS.get(p.stem, []) + [f"primary posting of {', '.join(primary)}"]})
    manifest = {"schemaVersion": 1, "corpusId": CORPUS_ID, "generated": datetime.date.today().isoformat(),
                "postings": postings,
                "cvs": [cv_entry(people[cid], rows[cid], samples) for cid in sorted(rows)],
                "fixtures": [fixture_entry(fx, samples, people) for fx in fixtures]}
    json.dump(manifest, sys.stdout, indent=2, ensure_ascii=False)
    sys.stdout.write("\n")


if __name__ == "__main__":
    main(sys.argv)
