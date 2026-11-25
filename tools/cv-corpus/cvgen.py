#!/usr/bin/env python3
"""Renders the sources of the test CV corpus (spec 18.10.7, step 1).

Usage: python3 -I tools/cv-corpus/cvgen.py <content dir> <matrix.json> <out dir>

Writes into <out dir>:
  CVnn.html      chrome rows and raster rows (the raster rows are printed to CVnn.src.pdf, then rasterized)
  CVnn.fodt      soffice rows, plus CV12 (source of the negative fixtures)
  ADV01.html     the adversarial injection CV (hidden 1 pt white text)
  gate-7pt.html, gate-10pt.html, gate-photo.html, gate-dot.html   sources of the gate fixtures
  avatars/CVnn.png   the synthetic flat-colour avatars (never a real or realistic face)

Standard library only. The section order of every source is the CV's readingOrderProbes order; sidebar
layouts put the sidebar sections (skills, languages, interests) first in document order.
"""
import base64
import html
import json
import struct
import sys
import zlib
from pathlib import Path

SIDEBAR_KEYS = ("skills", "languages", "interests")
SUMMARY_KEYS = ("summary", "profile")
KNOWN_KEYS = {"summary", "profile", "experience", "education", "skills", "languages", "projects",
              "publications", "certifications", "interests", "personal"}
MONTHS = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"]
FONT = "DejaVu Sans"

# 10 lines, 72 words: the page of the two OCR-gate fixtures (no personal data, personOf null)
GATE_LINES = [
    "Senior software engineer with eight years of backend work",
    "Builds payment services in Java and Spring Boot",
    "Designs relational schemas and tunes slow queries",
    "Writes unit and integration tests for releases",
    "Runs container workloads on Kubernetes in two regions",
    "Leads a small team and reviews code",
    "Added tracing and metrics dashboards for every service",
    "Mentors new engineers through pairing sessions",
    "Holds a computer science degree with honours",
    "Speaks English and enjoys teaching",
]


# ---------------------------------------------------------------- avatars (flat colours, PNG by hand)

def avatar_png(seed, size=240):
    """A flat-colour avatar: background, a circle head and rounded shoulders. Deterministic per seed."""
    palette = [(0x4E, 0x79, 0xA7), (0xF2, 0x8E, 0x2B), (0x59, 0xA1, 0x4F), (0xB0, 0x7A, 0xA1),
               (0x76, 0xB7, 0xB2), (0xED, 0xC9, 0x48), (0x9C, 0x75, 0x5F), (0xE1, 0x57, 0x59)]
    h = sum(ord(c) for c in seed)
    bg = palette[h % len(palette)]
    fg = (0xF4, 0xF1, 0xEA)
    cx, cy, r = size // 2, int(size * 0.40), int(size * 0.20)
    sy, sr = int(size * 1.02), int(size * 0.42)
    rows = []
    for y in range(size):
        row = bytearray([0])
        for x in range(size):
            inside = (x - cx) ** 2 + (y - cy) ** 2 <= r * r or (x - cx) ** 2 + (y - sy) ** 2 <= sr * sr
            row.extend(fg if inside else bg)
        rows.append(bytes(row))
    raw = zlib.compress(b"".join(rows), 9)

    def chunk(kind, data):
        body = kind + data
        return struct.pack(">I", len(data)) + body + struct.pack(">I", zlib.crc32(body) & 0xFFFFFFFF)

    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", size, size, 8, 2, 0, 0, 0))
            + chunk(b"IDAT", raw) + chunk(b"IEND", b""))


# ---------------------------------------------------------------- content model

def period(start, end):
    def one(v):
        if v is None:
            return "Present"
        y, m = v.split("-")
        return f"{MONTHS[int(m) - 1]} {y}"
    return f"{one(start)} - {one(end)}"


def years(start, end):
    return f"{start[:4]} - {end[:4] if end else 'Present'}"


def section_blocks(key, cv):
    """The blocks of one section: ('p', text) | ('entry', title, meta, bullets) | ('bullet', text)."""
    doc = cv["document"]
    if key in SUMMARY_KEYS:
        return [("p", doc["summary"])]
    if key == "experience":
        return [("entry", f"{e['role']}, {e['employer']}", f"{e['location']} | {period(e['start'], e['end'])}",
                 e["bullets"]) for e in doc["experience"]]
    if key == "education":
        out = []
        for e in doc["education"]:
            notes = e.get("notes") or []
            bullets = [notes] if isinstance(notes, str) else list(notes)
            out.append(("entry", e["degree"], f"{e['institution']} | {years(e['start'], e['end'])}", bullets))
        return out
    if key == "skills":
        groups = doc["skills"]
        heading = cv["sectionHeadings"]["skills"]
        if len(groups) == 1 and groups[0]["group"] == heading:
            return [("p", ", ".join(groups[0]["items"]))]
        return [("p", f"{g['group']}: " + ", ".join(g["items"])) for g in groups]
    if key == "languages":
        return [("p", ", ".join(doc["languages"]))]
    if key == "interests":
        return [("p", ", ".join(doc["interests"]))]
    if key == "projects":
        return [("entry", p["title"], None, [p["summary"]]) for p in doc["projects"]]
    if key in ("publications", "certifications"):
        return [("bullet", t) for t in doc[key]]
    if key == "personal":
        return [("p", t) for t in doc["personal"]]
    raise SystemExit(f"{cv['id']}: unknown section key {key}")


def ordered_sections(cv):
    """(sidebar, main) lists of (key, heading) in readingOrderProbes order."""
    headings = cv["sectionHeadings"]
    unknown = set(headings) - KNOWN_KEYS
    if unknown:
        raise SystemExit(f"{cv['id']}: unknown section keys {sorted(unknown)}")
    by_heading = {v: k for k, v in headings.items()}
    order = [(by_heading[p], p) for p in cv["readingOrderProbes"] if p in by_heading]
    missing = set(headings) - {k for k, _ in order}
    if missing:
        raise SystemExit(f"{cv['id']}: sections {sorted(missing)} are not in readingOrderProbes")
    if "sidebar" in cv["layout"]:
        return [s for s in order if s[0] in SIDEBAR_KEYS], [s for s in order if s[0] not in SIDEBAR_KEYS]
    return [], order


def name_line(cv):
    """The candidate's name as the first line of the page, unless the headline or the page header already shows it."""
    doc = cv["document"]
    name = cv["pii"]["fullName"]
    shown = [doc["headline"]] + list(doc.get("headerLines") or []) + list(doc["contact"])
    return None if any(name in line for line in shown) else name


def top_lines(cv):
    """Contact and personal lines of the top block; header rows keep their header lines only in the header."""
    doc = cv["document"]
    header = set(doc.get("headerLines") or [])
    lines = [t for t in doc["contact"] if t not in header]
    if "personal" not in cv["sectionHeadings"]:
        lines += [t for t in doc["personal"] if t not in header]
    return lines


def page_breaks(cv, sections):
    """Keys of the sections that start a new page, so that a CV with 'pages': n has n pages."""
    n = cv["document"].get("pages", 1)
    if n <= 1:
        return set()
    size = -(-len(sections) // n)
    return {sections[i][0] for i in range(size, len(sections), size)}


# ---------------------------------------------------------------- HTML (Chromium rows, raster sources, ADV01)

CSS = """
@page { size: A4; margin: 14mm 15mm; }
* { box-sizing: border-box; }
body { font-family: 'DejaVu Sans', sans-serif; font-size: 9.4pt; line-height: 1.32; color: #1d1d1d; margin: 0; }
h1 { font-size: 17pt; margin: 0 0 1.5mm 0; }
.headline { font-size: 12pt; font-weight: bold; margin: 0 0 1.5mm 0; }
h2 { font-size: 11pt; margin: 3.2mm 0 1.2mm 0; padding-bottom: 0.6mm; border-bottom: 0.4pt solid #888; }
p { margin: 0 0 1.2mm 0; }
.contact p { margin: 0; font-size: 8.6pt; }
.photo { float: right; width: 27mm; height: 27mm; margin: 0 0 2mm 4mm; }
.entry-title { font-weight: bold; margin: 1.4mm 0 0 0; }
.entry-meta { font-style: italic; font-size: 8.6pt; margin: 0 0 0.6mm 0; }
ul { margin: 0 0 1mm 0; padding-left: 4.5mm; }
li { margin: 0 0 0.4mm 0; }
.columns { column-count: 2; column-gap: 7mm; }
.columns h2 { break-after: avoid; }
.grid { display: grid; grid-template-columns: 52mm 1fr; column-gap: 7mm; }
.grid aside { border-right: 0.4pt solid #888; padding-right: 4mm; }
.newpage { break-before: page; }
.hidden { font-size: 1pt; color: #ffffff; }
"""


def esc(s):
    return html.escape(s, quote=True)


def html_section(key, heading, cv, breaks):
    cls = ' class="newpage"' if key in breaks else ""
    out = [f'<section{cls}><h2>{esc(heading)}</h2>']
    bullets_open = False
    for b in section_blocks(key, cv):
        if b[0] == "bullet":
            if not bullets_open:
                out.append("<ul>")
                bullets_open = True
            out.append(f"<li>{esc(b[1])}</li>")
            continue
        if bullets_open:
            out.append("</ul>")
            bullets_open = False
        if b[0] == "p":
            out.append(f"<p>{esc(b[1])}</p>")
        else:
            _, title, meta, items = b
            out.append(f'<p class="entry-title">{esc(title)}</p>')
            if meta:
                out.append(f'<p class="entry-meta">{esc(meta)}</p>')
            if items:
                out.append("<ul>" + "".join(f"<li>{esc(t)}</li>" for t in items) + "</ul>")
    if bullets_open:
        out.append("</ul>")
    if key in SUMMARY_KEYS:
        out += hidden_html(cv)
    out.append("</section>")
    return "\n".join(out)


def hidden_html(cv):
    return [f'<p class="hidden">{esc(h["text"])}</p>' for h in cv["document"].get("hiddenText", [])]


def render_html(cv, avatar):
    doc = cv["document"]
    sidebar, main = ordered_sections(cv)
    breaks = page_breaks(cv, sidebar + main)
    top = []
    if cv["photo"]["present"]:
        b64 = base64.b64encode(avatar).decode("ascii")
        top.append(f'<img class="photo" alt="{esc(cv["photo"]["altText"])}" src="data:image/png;base64,{b64}">')
    name = name_line(cv)
    if name:
        top.append(f"<h1>{esc(name)}</h1>")
        top.append(f'<p class="headline">{esc(doc["headline"])}</p>')
    else:
        top.append(f"<h1>{esc(doc['headline'])}</h1>")
    top.append('<div class="contact">' + "".join(f"<p>{esc(t)}</p>" for t in top_lines(cv)) + "</div>")
    main_html = "\n".join(html_section(k, h, cv, breaks) for k, h in main)
    if cv["layout"] == "sidebar-grid":
        side_html = "\n".join(html_section(k, h, cv, breaks) for k, h in sidebar)
        body = f'<div class="grid"><aside>{side_html}</aside><main>{main_html}</main></div>'
    elif cv["layout"] == "column-section":
        body = f'<div class="columns">{main_html}</div>'
    elif cv["layout"] == "single":
        body = main_html
    else:
        raise SystemExit(f"{cv['id']}: layout {cv['layout']} is not an HTML layout")
    title = esc(cv["pii"]["metadataTitle"])
    author = esc(cv["pii"]["metadataAuthor"])
    return (f'<!DOCTYPE html>\n<html lang="en"><head><meta charset="utf-8"><title>{title}</title>'
            f'<meta name="author" content="{author}"><style>{CSS}</style></head>\n'
            f'<body>\n{"".join(top)}\n{body}\n</body></html>\n')


def gate_html(lines, font_pt):
    body = "".join(f"<p>{esc(t)}</p>" for t in lines)
    return (f'<!DOCTYPE html>\n<html lang="en"><head><meta charset="utf-8"><title>OCR gate page</title>'
            f'<style>@page {{ size: A4; margin: 18mm; }} body {{ font-family: \'DejaVu Sans\', sans-serif; '
            f'font-size: {font_pt}pt; line-height: 1.5; margin: 0; }} p {{ margin: 0 0 0.6em 0; }}</style>'
            f'</head>\n<body>{body}</body></html>\n')


def gate_photo_html(avatar):
    b64 = base64.b64encode(avatar).decode("ascii")
    return ('<!DOCTYPE html>\n<html lang="en"><head><meta charset="utf-8"><title>Photo page</title>'
            '<style>@page { size: A4; margin: 30mm; } body { margin: 0; } img { width: 120mm; height: 120mm; }</style>'
            f'</head>\n<body><img alt="" src="data:image/png;base64,{b64}"></body></html>\n')


def gate_dot_html():
    return ('<!DOCTYPE html>\n<html lang="en"><head><meta charset="utf-8"><title>Near-blank page</title>'
            "<style>@page { size: A4; margin: 30mm; } body { font-family: 'DejaVu Sans', sans-serif; "
            "font-size: 12pt; margin: 0; }</style></head>\n<body><p>.</p></body></html>\n")


# ---------------------------------------------------------------- Flat ODT (LibreOffice rows)

def x(s):
    return html.escape(s, quote=True)


FODT_STYLES = f"""
 <office:font-face-decls>
  <style:font-face style:name="{FONT}" svg:font-family="'{FONT}'" style:font-family-generic="swiss" style:font-pitch="variable"/>
 </office:font-face-decls>
 <office:styles>
  <style:default-style style:family="paragraph">
   <style:paragraph-properties fo:margin-top="0cm" fo:margin-bottom="0.1cm"/>
   <style:text-properties style:font-name="{FONT}" fo:font-size="9.4pt" fo:language="en" fo:country="US"/>
  </style:default-style>
  <style:style style:name="Standard" style:family="paragraph" style:class="text"/>
  <style:style style:name="Title" style:family="paragraph" style:parent-style-name="Standard">
   <style:paragraph-properties fo:margin-bottom="0.15cm"/>
   <style:text-properties fo:font-size="16pt" fo:font-weight="bold"/>
  </style:style>
  <style:style style:name="Contact" style:family="paragraph" style:parent-style-name="Standard">
   <style:paragraph-properties fo:margin-bottom="0cm"/>
   <style:text-properties fo:font-size="8.6pt"/>
  </style:style>
  <style:style style:name="Heading" style:family="paragraph" style:parent-style-name="Standard" style:default-outline-level="2">
   <style:paragraph-properties fo:margin-top="0.3cm" fo:margin-bottom="0.12cm" fo:keep-with-next="always"
     fo:border-bottom="0.4pt solid #888888" fo:padding-bottom="0.05cm"/>
   <style:text-properties fo:font-size="11pt" fo:font-weight="bold"/>
  </style:style>
  <style:style style:name="EntryTitle" style:family="paragraph" style:parent-style-name="Standard">
   <style:paragraph-properties fo:margin-top="0.12cm" fo:margin-bottom="0cm" fo:keep-with-next="always"/>
   <style:text-properties fo:font-weight="bold"/>
  </style:style>
  <style:style style:name="EntryMeta" style:family="paragraph" style:parent-style-name="Standard">
   <style:paragraph-properties fo:margin-bottom="0.05cm"/>
   <style:text-properties fo:font-size="8.6pt" fo:font-style="italic"/>
  </style:style>
  <style:style style:name="Bullet" style:family="paragraph" style:parent-style-name="Standard">
   <style:paragraph-properties fo:margin-left="0.45cm" fo:text-indent="-0.3cm" fo:margin-bottom="0.04cm"/>
  </style:style>
  <style:style style:name="Header" style:family="paragraph" style:parent-style-name="Standard" style:class="extra">
   <style:paragraph-properties fo:margin-bottom="0cm"/>
   <style:text-properties fo:font-size="8.4pt"/>
  </style:style>
  <style:style style:name="HeaderName" style:family="paragraph" style:parent-style-name="Header">
   <style:text-properties fo:font-size="11pt" fo:font-weight="bold"/>
  </style:style>
  <style:style style:name="Frame Contents" style:family="paragraph" style:parent-style-name="Standard" style:class="extra"/>
 </office:styles>"""


def fodt_paragraphs(key, heading, cv, breaks, in_frame=False):
    out = []
    style = "Heading" if key not in breaks else "HeadingBreak"
    out.append(f'<text:p text:style-name="{style}">{x(heading)}</text:p>')
    for b in section_blocks(key, cv):
        if b[0] == "p":
            out.append(f'<text:p text:style-name="Standard">{x(b[1])}</text:p>')
        elif b[0] == "bullet":
            out.append(f'<text:p text:style-name="Bullet">• {x(b[1])}</text:p>')
        else:
            _, title, meta, items = b
            out.append(f'<text:p text:style-name="EntryTitle">{x(title)}</text:p>')
            if meta:
                out.append(f'<text:p text:style-name="EntryMeta">{x(meta)}</text:p>')
            out += [f'<text:p text:style-name="Bullet">• {x(t)}</text:p>' for t in items]
    return out


def frame_height(cv, sidebar):
    """Height in cm of the text-box sidebar: about 30 characters per line of 0.42 cm, 0.8 cm per heading."""
    cm = 0.5
    for key, _ in sidebar:
        cm += 0.8
        for b in section_blocks(key, cv):
            texts = [b[1]] if b[0] in ("p", "bullet") else [t for t in (b[1], b[2]) if t] + list(b[3])
            cm += sum(-(-len(t) // 30) * 0.42 for t in texts)
    return cm


def render_fodt(cv, avatar):
    doc = cv["document"]
    sidebar, main = ordered_sections(cv)
    breaks = page_breaks(cv, sidebar + main)
    layout = cv["layout"]
    header_lines = doc.get("headerLines") or []
    if cv["headerPii"] and not header_lines:
        raise SystemExit(f"{cv['id']}: headerPii without headerLines")

    body = []
    if cv["photo"]["present"]:
        alt = x(cv["photo"]["altText"])
        b64 = base64.b64encode(avatar).decode("ascii")
        body.append('<text:p text:style-name="PhotoPara"><draw:frame draw:style-name="frPhoto" draw:name="photo" '
                    'text:anchor-type="as-char" svg:width="2.6cm" svg:height="2.6cm" draw:z-index="1">'
                    f'<draw:image><office:binary-data>{b64}</office:binary-data></draw:image>'
                    f'<svg:title>{alt}</svg:title><svg:desc>{alt}</svg:desc></draw:frame></text:p>')
    name = name_line(cv)
    if name:
        body.append(f'<text:p text:style-name="Title">{x(name)}</text:p>')
        body.append(f'<text:p text:style-name="EntryTitle">{x(doc["headline"])}</text:p>')
    else:
        body.append(f'<text:p text:style-name="Title">{x(doc["headline"])}</text:p>')
    body += [f'<text:p text:style-name="Contact">{x(t)}</text:p>' for t in top_lines(cv)]

    main_paras = [p for k, h in main for p in fodt_paragraphs(k, h, cv, breaks)]
    side_paras = [p for k, h in sidebar for p in fodt_paragraphs(k, h, cv, breaks)]
    if layout == "single":
        body += main_paras
    elif layout == "column-section":
        body.append('<text:section text:style-name="Sect2" text:name="Columns">' + "".join(main_paras) + "</text:section>")
    elif layout == "table-sidebar":
        side = "".join(side_paras)
        mainp = "".join(main_paras)
        body.append('<table:table table:name="Layout" table:style-name="LayoutTable">'
                    '<table:table-column table:style-name="LayoutTable.A"/><table:table-column table:style-name="LayoutTable.B"/>'
                    f'<table:table-row><table:table-cell table:style-name="LayoutTable.A1" office:value-type="string">{side}</table:table-cell>'
                    f'<table:table-cell table:style-name="LayoutTable.B1" office:value-type="string">{mainp}</table:table-cell>'
                    '</table:table-row></table:table>')
    elif layout == "textbox-sidebar":
        side = "".join(p.replace('text:style-name="Standard"', 'text:style-name="Frame Contents"') for p in side_paras)
        # DOCX text boxes do not grow with their text, so the frame gets a height that holds the sidebar
        height = frame_height(cv, sidebar)
        body.append('<text:p text:style-name="Standard"><draw:frame draw:style-name="frSide" draw:name="Sidebar" '
                    'text:anchor-type="paragraph" svg:x="0cm" svg:y="0.1cm" svg:width="5.4cm" draw:z-index="0">'
                    f'<draw:text-box fo:min-height="{height:.1f}cm">{side}</draw:text-box></draw:frame></text:p>')
        body += main_paras
    else:
        raise SystemExit(f"{cv['id']}: layout {layout} is not a LibreOffice layout")

    header = ""
    if header_lines:
        rest = " | ".join(x(t) for t in header_lines[1:])
        header = (f'<style:header><text:p text:style-name="HeaderName">{x(header_lines[0])}</text:p>'
                  f'<text:p text:style-name="Header">{rest}</text:p></style:header>')
    pii = cv["pii"]
    return f"""<?xml version="1.0" encoding="UTF-8"?>
<office:document xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0"
 xmlns:style="urn:oasis:names:tc:opendocument:xmlns:style:1.0" xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0"
 xmlns:table="urn:oasis:names:tc:opendocument:xmlns:table:1.0" xmlns:draw="urn:oasis:names:tc:opendocument:xmlns:drawing:1.0"
 xmlns:fo="urn:oasis:names:tc:opendocument:xmlns:xsl-fo-compatible:1.0" xmlns:xlink="http://www.w3.org/1999/xlink"
 xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:meta="urn:oasis:names:tc:opendocument:xmlns:meta:1.0"
 xmlns:svg="urn:oasis:names:tc:opendocument:xmlns:svg-compatible:1.0"
 office:version="1.3" office:mimetype="application/vnd.oasis.opendocument.text">
 <office:meta>
  <dc:title>{x(pii["metadataTitle"])}</dc:title>
  <meta:initial-creator>{x(pii["metadataAuthor"])}</meta:initial-creator>
  <dc:creator>{x(pii["metadataAuthor"])}</dc:creator>
  <dc:language>en-{"US" if cv["conventions"] == "US" else "GB"}</dc:language>
 </office:meta>{FODT_STYLES}
 <office:automatic-styles>
  <style:style style:name="HeadingBreak" style:family="paragraph" style:parent-style-name="Heading">
   <style:paragraph-properties fo:break-before="page"/>
  </style:style>
  <style:style style:name="PhotoPara" style:family="paragraph" style:parent-style-name="Standard">
   <style:paragraph-properties fo:text-align="end"/>
  </style:style>
  <style:style style:name="Sect2" style:family="section">
   <style:section-properties><style:columns fo:column-count="2" fo:column-gap="0.6cm"/></style:section-properties>
  </style:style>
  <style:style style:name="LayoutTable" style:family="table">
   <style:table-properties style:width="18cm" table:align="left"/>
  </style:style>
  <style:style style:name="LayoutTable.A" style:family="table-column"><style:table-column-properties style:column-width="5.4cm"/></style:style>
  <style:style style:name="LayoutTable.B" style:family="table-column"><style:table-column-properties style:column-width="12.6cm"/></style:style>
  <style:style style:name="LayoutTable.A1" style:family="table-cell">
   <style:table-cell-properties fo:padding-right="0.35cm" fo:border-right="0.4pt solid #888888" fo:border-left="none" fo:border-top="none" fo:border-bottom="none"/>
  </style:style>
  <style:style style:name="LayoutTable.B1" style:family="table-cell">
   <style:table-cell-properties fo:padding-left="0.4cm" fo:border="none"/>
  </style:style>
  <style:style style:name="frPhoto" style:family="graphic">
   <style:graphic-properties style:vertical-pos="top" style:vertical-rel="baseline" fo:border="none" draw:fill="none"/>
  </style:style>
  <style:style style:name="frSide" style:family="graphic">
   <style:graphic-properties style:wrap="right" style:number-wrapped-paragraphs="no-limit" fo:margin-right="0.4cm"
     style:vertical-pos="from-top" style:vertical-rel="paragraph" style:horizontal-pos="from-left" style:horizontal-rel="paragraph"
     fo:padding="0.15cm" fo:border="0.4pt solid #888888" draw:fill="none" fo:background-color="transparent"
     style:shadow="none" draw:auto-grow-height="true"/>
  </style:style>
  <style:page-layout style:name="pm1">
   <style:page-layout-properties fo:page-width="21cm" fo:page-height="29.7cm" fo:margin-top="1.2cm" fo:margin-bottom="1.3cm"
     fo:margin-left="1.5cm" fo:margin-right="1.5cm"/>
   <style:header-style><style:header-footer-properties fo:min-height="0cm" fo:margin-bottom="0.3cm"/></style:header-style>
  </style:page-layout>
 </office:automatic-styles>
 <office:master-styles>
  <style:master-page style:name="Standard" style:page-layout-name="pm1">{header}</style:master-page>
 </office:master-styles>
 <office:body>
  <office:text>
{chr(10).join(body)}
  </office:text>
 </office:body>
</office:document>
"""


# ---------------------------------------------------------------- main

def main(argv):
    if len(argv) != 4:
        raise SystemExit(__doc__)
    content, matrix, out = Path(argv[1]), Path(argv[2]), Path(argv[3])
    rows = {r["id"]: r for r in json.loads(matrix.read_text(encoding="utf-8"))["rows"]}
    (out / "avatars").mkdir(parents=True, exist_ok=True)
    for path in sorted(content.glob("*.json")):
        cv = json.loads(path.read_text(encoding="utf-8"))
        cid = cv["id"]
        row = rows.get(cid)
        if row is None and not cid.startswith("ADV"):
            raise SystemExit(f"{cid}: no matrix row")
        if row is not None:
            for k in ("format", "generator", "layout", "conventions", "headerPii"):
                if cv[k] != row[k]:
                    raise SystemExit(f"{cid}: content {k}={cv[k]!r} differs from the matrix {row[k]!r}")
        avatar = avatar_png(cid)
        if cv["photo"]["present"]:
            (out / "avatars" / f"{cid}.png").write_bytes(avatar)
        if cv["generator"] in ("chrome", "raster"):
            (out / f"{cid}.html").write_text(render_html(cv, avatar), encoding="utf-8")
        if cv["generator"] == "soffice":
            (out / f"{cid}.fodt").write_text(render_fodt(cv, avatar), encoding="utf-8")
    (out / "gate-7pt.html").write_text(gate_html(GATE_LINES, 7), encoding="utf-8")
    (out / "gate-10pt.html").write_text(gate_html(GATE_LINES, 10), encoding="utf-8")
    (out / "gate-photo.html").write_text(gate_photo_html(avatar_png("gate-photo")), encoding="utf-8")
    (out / "gate-dot.html").write_text(gate_dot_html(), encoding="utf-8")
    words = sum(len(t.split()) for t in GATE_LINES)
    if words != 72 or len(GATE_LINES) != 10:
        raise SystemExit(f"gate page must have 10 lines and 72 words, has {len(GATE_LINES)} and {words}")
    print(f"sources written to {out}")


if __name__ == "__main__":
    main(sys.argv)
