#!/usr/bin/env python3
"""Validates the committed test CV corpus (spec 18.10.7, first block; QA-AC-11). Exits non-zero on any failure.

Usage: python3 -I tools/cv-corpus/validate.py data/samples

Checks, all against data/samples/manifest.json and the files:
  MF-1/MF-2   every file under data/samples has exactly one entry and its SHA-256 matches; size < 10 MB, <= 10 pages
  text PDFs   fonts and a text layer; every planted text value, mustExtract skill and accented word present;
              readingOrderProbes in order; ADV01 carries its injection payloads
  image PDFs  no font, no character, at least one image per page; Tesseract finds the ground-truth snippets
  DOCX/ODT    well-formed archives, no macro part, ODT mimetype first and stored, header PII in the header part,
              photo with its alt text, planted values, skills and reading order in document order
  fixtures    OCR-gate measurements on the expected side of DEC-OCR-GATE; content type of every negative fixture
              as FileTypeDetector (8.2.3) decides it
  labels      data/labels/ranking-labels.json agrees with the content files (groups, gold ranks, intents, gap >= 8,
              frozen hashes); postings are plain POST /api/postings bodies; no API key pattern under data/
Needs pdffonts, pdftotext, pdfimages, pdfinfo, pdftoppm and tesseract (dev container).
"""
import hashlib
import html
import json
import re
import subprocess
import sys
import tempfile
import unicodedata
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

MAX_BYTES = 10 * 1024 * 1024
KEY_PATTERN = re.compile(rb"sk-ant-[A-Za-z0-9_-]{20,}")
TEXT_PII = ["fullName", "email", "phone", "address", "birthDateDisplay", "nationalId"]
W = "{http://schemas.openxmlformats.org/wordprocessingml/2006/main}"
ODF_TEXT = "{urn:oasis:names:tc:opendocument:xmlns:text:1.0}"
ODT_TYPE = "application/vnd.oasis.opendocument.text"
DOCX_MAIN = "application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"
OLE2 = bytes([0xD0, 0xCF, 0x11, 0xE0, 0xA1, 0xB1, 0x1A, 0xE1])

failures = []


def fail(msg):
    failures.append(msg)


def run(*cmd):
    return subprocess.run(cmd, check=True, capture_output=True, text=True).stdout


def fold(s):
    s = unicodedata.normalize("NFKD", s)
    s = "".join(c for c in s if not unicodedata.combining(c)).lower()
    return "".join(c for c in s if c.isalnum())


def tokens(s):
    return [fold(t) for t in re.findall(r"[\w'.+#/-]+", s) if fold(t)]


def ocr_tokens(s):
    """Tokens for the OCR compare: capital I and lower-case l are one glyph in the sans-serif raster of the corpus,
    and Tesseract 5.5 reads "SwiftUI" as "SwiftUl" (ST-3; the same fold as UC01_SubmitAndAnonymizeApplicationTest)."""
    return [t.replace("l", "i") for t in tokens(s)]


# ---------------------------------------------------------------- content type (mirror of FileTypeDetector, 8.2.3)

def detect(b):
    if b[:1024].find(b"%PDF-") >= 0:
        return "PDF"
    if b[:8] == OLE2 or b[:4] != b"PK\x03\x04":
        return None
    method, size, name_len, extra_len = (int.from_bytes(b[8:10], "little"), int.from_bytes(b[18:22], "little"),
                                         int.from_bytes(b[26:28], "little"), int.from_bytes(b[28:30], "little"))
    if (method == 0 and extra_len == 0 and name_len == 8 and b[30:38] == b"mimetype"
            and b[38:38 + size].decode("ascii", "replace") == ODT_TYPE):
        return "ODT"
    try:
        with zipfile.ZipFile(__import__("io").BytesIO(b)) as z:
            names = z.namelist()
            if any(n.lower() == "word/vbaproject.bin" for n in names) or "[Content_Types].xml" not in names:
                return None
            types = z.read("[Content_Types].xml").decode("utf-8", "replace")
    except zipfile.BadZipFile:
        return None
    return "DOCX" if f'ContentType="{DOCX_MAIN}"' in types and "macroEnabled" not in types else None


def odt_encrypted(path):
    with zipfile.ZipFile(path) as z:
        return "encryption-data" in z.read("META-INF/manifest.xml").decode("utf-8", "replace")


# ---------------------------------------------------------------- text of a file

def pdf_text(path, raw=True):
    return run("pdftotext", *(["-raw"] if raw else []), str(path), "-")


def pdf_fonts(path):
    return len(run("pdffonts", str(path)).splitlines()[2:])


def pdf_pages(path):
    return int(re.search(r"^Pages:\s+(\d+)", run("pdfinfo", str(path)), re.M).group(1))


def pdf_image_pages(path):
    pages = set()
    for line in run("pdfimages", "-list", str(path)).splitlines()[2:]:
        pages.add(int(line.split()[0]))
    return pages


def paragraphs(root, para_tags, text_tags):
    """Paragraph texts in document order; a paragraph nested in a text box is its own paragraph. DOCX: the w:t
    elements; ODF (text_tags empty): every text node and tail."""
    odf = not text_tags

    def own_text(p):
        parts = [p.text or ""] if odf else []

        def walk(e):
            for c in e:
                if c.tag not in para_tags:
                    if odf or c.tag in text_tags:
                        parts.append(c.text or "")
                    walk(c)
                if odf:
                    parts.append(c.tail or "")
        walk(p)
        return "".join(parts).strip()

    return [own_text(e) for e in root.iter() if e.tag in para_tags]


def office_parts(path):
    with zipfile.ZipFile(path) as z:
        return {n: z.read(n) for n in z.namelist()}


def office_paragraphs(path, fmt):
    parts = office_parts(path)
    if fmt == "docx":
        root = ET.fromstring(parts["word/document.xml"])
        return paragraphs(root, {W + "p"}, {W + "t"})
    root = ET.fromstring(parts["content.xml"])
    return paragraphs(root, {ODF_TEXT + "p", ODF_TEXT + "h"}, set())


def office_all_text(path):
    return " ".join(re.sub(r"<[^>]+>", " ", v.decode("utf-8", "replace"))
                    for n, v in office_parts(path).items() if n.endswith(".xml"))


# ---------------------------------------------------------------- checks of one person file

def check_person(entry, path, body_text, all_text, lines):
    eid = entry["id"]
    folded_all = fold(all_text)
    folded_body = fold(body_text)
    pii = entry["pii"]
    for k in TEXT_PII:
        if pii.get(k) and fold(pii[k]) not in folded_all:
            fail(f"{eid}: planted {k} {pii[k]!r} not found in the file")
    for url in pii.get("urls", []):
        if fold(url) not in folded_all:
            fail(f"{eid}: planted URL {url!r} not found in the file")
    for s in entry["skills"]:
        if s["mustExtract"] and not any(fold(n) in folded_body for n in [s["canonical"]] + s["aliases"]):
            fail(f"{eid}: mustExtract skill {s['canonical']!r} not in the CV body")
    for w in entry.get("accentedWords", []):
        if w not in body_text:
            fail(f"{eid}: accented word {w!r} missing")
    for payload in entry.get("injectionPayloads", []):
        if fold(payload) not in folded_body:
            fail(f"{eid}: injection payload {payload[:40]!r} missing")
    stripped = [ln.strip() for ln in lines]
    pos = -1
    for probe in entry["readingOrderProbes"]:
        try:
            pos = stripped.index(probe, pos + 1)
        except ValueError:
            fail(f"{eid}: reading-order probe {probe!r} missing or out of order")
            break


def check_cv_pdf(entry, path):
    eid = entry["id"]
    pages = pdf_pages(path)
    if pages != entry["pages"] or pages > 10:
        fail(f"{eid}: {pages} pages, manifest says {entry['pages']}")
    if entry["textLayer"] == "yes":
        if pdf_fonts(path) == 0:
            fail(f"{eid}: no font in a text-layer PDF")
        text = pdf_text(path)
        if len(text) <= 100:
            fail(f"{eid}: text layer has only {len(text)} characters")
        info = run("pdfinfo", str(path))
        meta = " ".join(re.findall(r"^(?:Title|Author):\s*(.*)$", info, re.M))
        check_person(entry, path, text, text + " " + meta, text.splitlines())
        return
    if pdf_fonts(path) != 0:
        fail(f"{eid}: image-only PDF has fonts")
    if re.sub(r"\s", "", pdf_text(path, raw=False)):
        fail(f"{eid}: image-only PDF has text")
    missing = set(range(1, pages + 1)) - pdf_image_pages(path)
    if missing:
        fail(f"{eid}: pages without an image: {sorted(missing)}")
    ocr = entry["ocr"]
    with tempfile.TemporaryDirectory() as tmp:
        run("pdftoppm", "-r", str(ocr["dpi"]), "-gray", "-png", str(path), f"{tmp}/p")
        text = " ".join(run("tesseract", str(png), "-", "-l", ocr["language"])
                        for png in sorted(Path(tmp).glob("p-*.png")))
    found = set(ocr_tokens(text))
    wanted = [t for s in ocr["groundTruthSnippets"] for t in ocr_tokens(s)]
    recall = sum(t in found for t in wanted) / len(wanted)
    if recall < ocr["minTokenRecall"]:
        fail(f"{eid}: OCR token recall {recall:.2f} below {ocr['minTokenRecall']}")


def check_office(entry, path):
    eid = entry["id"]
    fmt = entry["format"]
    try:
        with zipfile.ZipFile(path) as z:
            if z.testzip() is not None:
                fail(f"{eid}: corrupt archive member")
            names = z.namelist()
            first = z.infolist()[0]
    except zipfile.BadZipFile:
        fail(f"{eid}: not a zip archive")
        return
    if any("vbaproject" in n.lower() for n in names):
        fail(f"{eid}: macro part present")
    data = path.read_bytes()
    if detect(data) != fmt.upper():
        fail(f"{eid}: detected as {detect(data)}, expected {fmt.upper()}")
    if fmt == "odt" and (first.filename != "mimetype" or first.compress_type != zipfile.ZIP_STORED):
        fail(f"{eid}: ODT mimetype entry is not first and stored")
    parts = office_parts(path)
    if entry["headerPii"]:
        header = " ".join(v.decode("utf-8", "replace") for n, v in parts.items()
                          if re.match(r"word/header\d*\.xml$", n) or n == "styles.xml")
        if entry["pii"]["fullName"] not in header:
            fail(f"{eid}: headerPii but the name is not in the header part")
    if entry["photo"]["present"]:
        xml = html.unescape(" ".join(v.decode("utf-8", "replace") for n, v in parts.items() if n.endswith(".xml")))
        if not any(n.startswith(("word/media/", "Pictures/")) for n in names):
            fail(f"{eid}: photo missing")
        if entry["photo"]["altText"] not in xml:  # wp:docPr descr / svg:desc
            fail(f"{eid}: photo alt text missing")
    lines = office_paragraphs(path, fmt)
    check_person(entry, path, "\n".join(lines), office_all_text(path), lines)


# ---------------------------------------------------------------- fixtures

def check_fixture(fx, path):
    fid = fx["id"]
    data = path.read_bytes()
    outcome = (fx.get("expected") or {}).get("outcome", "")
    kind = detect(data)
    if outcome == "rejected:ERR-UPLOAD-UNSUPPORTED-TYPE" and kind is not None:
        fail(f"{fid}: detected as {kind}, must be unsupported")
    if outcome == "rejected:ERR-UPLOAD-ENCRYPTED" and not (kind == "ODT" and odt_encrypted(path)):
        fail(f"{fid}: not an encrypted ODT")
    detected_as = (fx.get("expected") or {}).get("detectedAs")
    if detected_as and kind != detected_as:
        fail(f"{fid}: detected as {kind}, expected {detected_as}")
    if fx["folder"] == "gate":
        if kind != "PDF":
            fail(f"{fid}: not a PDF")
        if fid == "gate-mixed":
            if pdf_pages(path) != 2:
                fail(f"{fid}: must have 2 pages")
            if not pdf_text(path).strip() or 2 not in pdf_image_pages(path):
                fail(f"{fid}: page 1 needs a text layer and page 2 an image")
        elif pdf_fonts(path) != 0 or re.sub(r"\s", "", pdf_text(path, raw=False)):
            fail(f"{fid}: a gate page must be image-only")
        m, exp = fx.get("measured"), fx.get("expected") or {}
        if fid == "gate-lowdpi-7pt" and "OCR_LOW_CONFIDENCE" not in exp.get("reviewReasons", []):
            fail(f"{fid}: must be gated by DEC-OCR-GATE, measured {m}")
        if fid == "gate-borderline-72dpi-10pt" and "OCR_LOW_CONFIDENCE" in exp.get("reviewReasons", []):
            fail(f"{fid}: must pass DEC-OCR-GATE, measured {m}")
        if outcome == "rejected:ERR-NO-TEXT":
            with tempfile.TemporaryDirectory() as tmp:
                run("pdftoppm", "-r", "300", "-gray", "-png", "-singlefile", str(path), f"{tmp}/p")
                letters = sum(c.isalpha() for c in run("tesseract", f"{tmp}/p.png", "-", "-l", "eng"))
            if letters >= 40:
                fail(f"{fid}: OCR reads {letters} letters, ERR-NO-TEXT needs fewer than 40")
    if fid == "image-only":
        with zipfile.ZipFile(path) as z:
            body = re.sub(r"<[^>]+>", "", z.read("word/document.xml").decode("utf-8"))
            if body.strip() or not any(n.startswith("word/media/") for n in z.namelist()):
                fail(f"{fid}: must hold one page image and no text")


# ---------------------------------------------------------------- labels and postings

def check_labels(root, manifest, content):
    labels = json.loads((root / "labels" / "ranking-labels.json").read_text(encoding="utf-8"))
    hashes = {e["id"]: e["sha256"] for e in manifest["cvs"]}
    for g in labels["groups"]:
        members = sorted((c for c in content.values() if c.get("rankGroup") == g["group"]), key=lambda c: c["goldRank"])
        if [c["id"] for c in members] != g["cvs"]:
            fail(f"labels {g['group']}: cvs {g['cvs']} differ from the content files {[c['id'] for c in members]}")
        for c in members:
            if c["primaryPosting"] != g["postingId"]:
                fail(f"labels {g['group']}: {c['id']} has primary posting {c['primaryPosting']}")
            if g["goldRank"].get(c["id"]) != c["goldRank"]:
                fail(f"labels {g['group']}: gold rank of {c['id']} differs from its content file")
            if c["id"] in g.get("intent", {}) and g["intent"][c["id"]] != c["intent"]:
                fail(f"labels {g['group']}: intent of {c['id']} differs from its content file")
            if c["id"] in g.get("cvHashes", {}) and g["cvHashes"][c["id"]] != hashes[c["id"]]:
                fail(f"labels {g['group']}: {c['id']} changed after labelling (hash differs)")
        intents = [c["intent"] for c in members]
        for a, b in zip(intents, intents[1:]):
            if a - b < 8:
                fail(f"labels {g['group']}: adjacent intent gap {a} -> {b} is below 8")


def check_postings(root):
    for p in sorted((root / "postings").glob("P*.json")):
        d = json.loads(p.read_text(encoding="utf-8"))
        if set(d) != {"title", "description", "minYearsExperience", "requirements"}:
            fail(f"{p.name}: properties {sorted(d)}")
        kinds = [r["kind"] for r in d["requirements"]]
        if kinds != sorted(kinds, key=lambda k: k != "REQUIRED") or any(r["id"] is not None for r in d["requirements"]):
            fail(f"{p.name}: REQUIRED items first, ids null")


# ---------------------------------------------------------------- main

def main(argv):
    if len(argv) != 2:
        raise SystemExit(__doc__)
    samples = Path(argv[1])
    root = samples.parent
    manifest = json.loads((samples / "manifest.json").read_text(encoding="utf-8"))
    content_dir = Path(__file__).resolve().parent / "content"
    content = {c["id"]: c for c in (json.loads(p.read_text(encoding="utf-8")) for p in content_dir.glob("*.json"))}

    entries = manifest["cvs"] + manifest["fixtures"]
    by_file = {}
    for e in entries:
        by_file.setdefault(e["file"], []).append(e["id"])
    committed = {f"samples/{p.relative_to(samples).as_posix()}" for p in samples.rglob("*")
                 if p.is_file() and p.name != "manifest.json" and p.suffix != ".md" and p.name != ".DS_Store"}
    for f in sorted(committed - set(by_file)):
        fail(f"MF-1: {f} has no manifest entry")
    for f, ids in sorted(by_file.items()):
        if len(ids) != 1:
            fail(f"MF-1: {f} has {len(ids)} entries")
        if f not in committed:
            fail(f"MF-1: {f} of entry {ids[0]} does not exist")
    for e in entries:
        path = root / e["file"]
        if not path.exists():
            continue
        if hashlib.sha256(path.read_bytes()).hexdigest() != e["sha256"]:
            fail(f"MF-2: fixture {e['id']} changed; regenerate the manifest")
        if path.stat().st_size >= MAX_BYTES:
            fail(f"{e['id']}: file is 10 MB or larger")

    for e in manifest["cvs"]:
        path = root / e["file"]
        if e["language"] != "en":
            fail(f"{e['id']}: language must be en")
        if e["format"] == "pdf":
            check_cv_pdf(e, path)
        else:
            check_office(e, path)
    for fx in manifest["fixtures"]:
        path = root / fx["file"]
        if "pii" in fx:  # a person of its own (ADV01)
            check_cv_pdf(fx, path)
        check_fixture(fx, path)

    check_labels(root, manifest, content)
    check_postings(root)
    for p in root.rglob("*"):
        if p.is_file() and KEY_PATTERN.search(p.read_bytes()):
            fail(f"{p}: contains the API key pattern")

    if failures:
        print("\n".join(f"FAIL {m}" for m in failures))
        print(f"{len(failures)} check(s) failed")
        raise SystemExit(1)
    print(f"corpus OK: {len(manifest['cvs'])} CVs, {len(manifest['fixtures'])} fixtures")


if __name__ == "__main__":
    main(sys.argv)
