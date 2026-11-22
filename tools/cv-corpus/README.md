# Test CV corpus recipe (`tools/cv-corpus/`)

The recipe that produces the 20 fictional English test CVs `data/samples/CV01..CV20`, the `gate/`, `negative/` and
`adversarial/` fixtures and `data/samples/manifest.json` (spec 18.10, DEC-DATA). Tooling outside the Maven reactor:
nothing in `ecsp.jar` depends on it, `./mvnw verify` never runs it, and no step reads `.apikey` or calls an LLM.
Every CV is English and every person is fictional (content rules of 18.10.7).

## Files

| File | Role |
|---|---|
| `content/CVnn.json`, `content/ADV01.json` | one fictional person each: identity, planted personal values, skills, sections, intent score and the `document` text (written by the coding agents, AL2-CORPUS and MU2-CORPUS) |
| `matrix.json` | the 20 rows of the matrix of 18.10.1 (format, generator, layout, conventions, text layer, photo, header PII, pages) |
| `fixtures.json` | the extra sets of 18.10.1 (`gate/`, `negative/`, `adversarial/`) with their expected outcomes |
| `cvgen.py` | step 1: renders the sources (HTML+CSS for Chromium and raster rows, Flat ODT for LibreOffice rows, gate pages, synthetic flat-colour avatars) |
| `pdfmeta.py` | sets PDF Author and Title of the Chromium rows (Chromium writes only the title) |
| `docx16.py` | the python-docx row CV16 and `negative/image-only.docx` |
| `manifest.py` | writes `manifest.json` from the content files, the matrix, `fixtures.json` and the files; enforces MF-4; measures the OCR-gate pages with Tesseract |
| `labels.py` | writes the content-derived parts of `data/labels/ranking-labels.json` (intent, frozen hashes) |
| `validate.py` | the first validation block of 18.10.7 (exit 1 on any failure) |
| `CorpusCheck.java` | the same corpus read with the application's libraries (PDFBox, Tika, FileTypeDetector rules) |
| `generate.sh` | runs every step in order |

## Preflight (once per dev container)

```bash
sudo apt-get install -y --no-install-recommends libreoffice-writer fonts-dejavu poppler-utils qpdf python3-venv unzip
python3 -m venv /tmp/cv-venv && /tmp/cv-venv/bin/pip install img2pdf python-docx msoffcrypto-tool pypdf
npx --yes playwright@1.63.0 install chromium-headless-shell
tesseract --list-langs | grep -E '^(eng|osd)$'
```

## Generate and validate (repository root, inside the dev container)

```bash
sh tools/cv-corpus/generate.sh        # sources -> data/samples, manifest, labels, then validate.py
```

From the host: `scripts/dev sh tools/cv-corpus/generate.sh`. Scratch output goes to `build/cv-corpus/` (ignored by git).
`encrypted.odt` and `testWORD_sdtInTextBox.docx` are copied from the Apache Tika test corpus and are not regenerated
(licence notes in `NOTICE.md` of their folders).

Then the check with the application's libraries, from `backend/`:

```bash
./mvnw -q -B -DskipTests install -Pbackend-only
./mvnw -q -B -pl ecsp-infrastructure dependency:build-classpath -Dmdep.outputFile=/tmp/cp.txt
CP="$(cat /tmp/cp.txt):ecsp-infrastructure/target/classes:ecsp-application/target/classes:ecsp-domain/target/classes"
java -cp "$CP" ../tools/cv-corpus/CorpusCheck.java ../data/samples/manifest.json
```

`CorpusCheck` uses the application's `FileTypeDetector` when it is on the class path and otherwise a built-in mirror of
its rules (8.2.3); it prints which one it used.

The visual check is mandatory before a commit: render every output with `pdftoppm -r 80 -png` (DOCX and ODT after
`soffice --headless -env:UserInstallation=file:///tmp/lo-profile --convert-to pdf`) and look for overlaps, clipped
text and floating photos.

## Notes

- Regeneration is not byte-identical (LibreOffice and Chromium stamp dates), so a regeneration always rewrites the
  manifest hashes and the frozen `cvHashes` of the labels in the same pull request.
- Section order in every file is the CV's `readingOrderProbes` order; sidebar layouts put the sidebar sections
  (skills, languages, interests) first in document order.
- The OCR-gate fixtures are clean low-resolution exports, not scan simulation (DEC-DATA). `manifest.py` measures them
  with the Tesseract CLI (`eng`, PSM 1, page rendered at 300 DPI, character-weighted mean confidence) and derives the
  expected review flags from DEC-OCR-GATE; `validate.py` requires `gate-lowdpi-7pt` to be gated and
  `gate-borderline-72dpi-10pt` to pass. The figures differ slightly from Tess4J inside the application.
- Gold ranks and annotator rankings of `ranking-labels.json` are never generated; `validate.py` checks that they agree
  with the content files and that adjacent intents differ by at least 8 points.
