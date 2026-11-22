#!/usr/bin/env python3
"""The python-docx row CV16 and the negative fixture image-only.docx (spec 18.10.7, steps 4 and 7).

Usage: /tmp/cv-venv/bin/python -I tools/cv-corpus/docx16.py <content/CV16.json> <out.docx>
       /tmp/cv-venv/bin/python -I tools/cv-corpus/docx16.py --image-only <page.png> <out.docx>

CV16 is the second DOCX generator (a Word-style package written by python-docx, not by LibreOffice): a layout
table with the sidebar cell first in document order and the personal data in the page header part.
"""
import json
import sys
from pathlib import Path

from docx import Document
from docx.enum.table import WD_TABLE_ALIGNMENT
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Cm, Pt

sys.path.insert(0, str(Path(__file__).resolve().parent))  # -I drops the script directory; cvgen is a sibling
import cvgen  # noqa: E402


def base_document():
    doc = Document()
    section = doc.sections[0]
    section.page_width, section.page_height = Cm(21), Cm(29.7)
    section.left_margin = section.right_margin = Cm(1.5)
    section.top_margin, section.bottom_margin = Cm(1.4), Cm(1.3)
    normal = doc.styles["Normal"]
    normal.font.name = cvgen.FONT
    normal.font.size = Pt(9.4)
    normal.paragraph_format.space_after = Pt(2)
    return doc


def no_borders(table):
    borders = OxmlElement("w:tblBorders")
    for edge in ("top", "left", "bottom", "right", "insideH", "insideV"):
        e = OxmlElement(f"w:{edge}")
        e.set(qn("w:val"), "nil")
        borders.append(e)
    table._tbl.tblPr.append(borders)


def add_section(cell, key, heading, cv):
    h = cell.add_paragraph()
    run = h.add_run(heading)
    run.bold = True
    run.font.size = Pt(11)
    h.paragraph_format.space_before = Pt(7)
    h.paragraph_format.keep_with_next = True
    for b in cvgen.section_blocks(key, cv):
        if b[0] == "p":
            cell.add_paragraph(b[1])
        elif b[0] == "bullet":
            cell.add_paragraph("• " + b[1])
        else:
            _, title, meta, items = b
            t = cell.add_paragraph()
            t.add_run(title).bold = True
            t.paragraph_format.space_after = Pt(0)
            if meta:
                m = cell.add_paragraph()
                r = m.add_run(meta)
                r.italic = True
                r.font.size = Pt(8.6)
            for item in items:
                p = cell.add_paragraph("• " + item)
                p.paragraph_format.left_indent = Cm(0.45)
                p.paragraph_format.first_line_indent = Cm(-0.3)


def cv16(content, out):
    cv = json.loads(Path(content).read_text(encoding="utf-8"))
    if cv["generator"] != "python-docx" or cv["layout"] != "table-sidebar":
        raise SystemExit(f"{cv['id']}: not the python-docx table-sidebar row")
    doc = base_document()
    header_lines = cv["document"]["headerLines"]
    header = doc.sections[0].header
    name = header.paragraphs[0]
    name_run = name.add_run(header_lines[0])
    name_run.bold = True
    name_run.font.size = Pt(11)
    rest = header.add_paragraph(" | ".join(header_lines[1:]))
    rest.runs[0].font.size = Pt(8.4)

    body = doc.add_paragraph()
    title = body.add_run(cv["document"]["headline"])
    title.bold = True
    title.font.size = Pt(16)
    for line in cvgen.top_lines(cv):
        doc.add_paragraph(line).runs[0].font.size = Pt(8.6)

    sidebar, main = cvgen.ordered_sections(cv)
    table = doc.add_table(rows=1, cols=2)
    table.alignment = WD_TABLE_ALIGNMENT.LEFT
    table.autofit = False
    no_borders(table)
    side, right = table.rows[0].cells
    side.width, right.width = Cm(5.4), Cm(12.6)
    for k, h in sidebar:
        add_section(side, k, h, cv)
    for k, h in main:
        add_section(right, k, h, cv)
    for cell in (side, right):  # drop the empty first paragraph python-docx puts into every cell
        first = cell.paragraphs[0]
        if not first.text:
            first._element.getparent().remove(first._element)

    props = doc.core_properties
    props.author = cv["pii"]["metadataAuthor"]
    props.last_modified_by = cv["pii"]["metadataAuthor"]
    props.title = cv["pii"]["metadataTitle"]
    props.language = "en-GB" if cv["conventions"] == "UK" else "en-US"
    props.comments = ""
    props.revision = 1
    doc.save(out)


def image_only(png, out):
    doc = base_document()
    doc.add_paragraph().add_run().add_picture(png, width=Cm(18))
    props = doc.core_properties
    props.author = ""
    props.last_modified_by = ""
    props.title = ""
    props.comments = ""
    props.revision = 1
    doc.save(out)


def main(argv):
    if len(argv) == 4 and argv[1] == "--image-only":
        image_only(argv[2], argv[3])
    elif len(argv) == 3:
        cv16(argv[1], argv[2])
    else:
        raise SystemExit(__doc__)


if __name__ == "__main__":
    main(sys.argv)
