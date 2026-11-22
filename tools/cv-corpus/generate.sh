#!/bin/sh
# Regenerates the test CV corpus under data/samples (spec 18.10.7). Run from the repository root inside the dev
# container after the preflight of README.md. No step reads .apikey or calls an LLM.
set -eu

B=build/cv-corpus
S=data/samples
PY=/tmp/cv-venv/bin/python
PW="npx --yes playwright@1.63.0"
LO="soffice --headless -env:UserInstallation=file:///tmp/lo-profile"   # private profile: no host user name in metadata

rm -rf "$B"
mkdir -p "$B/raster" "$B/neg" "$S/gate" "$S/negative" "$S/adversarial"

# 1. sources: Flat ODT for soffice rows, HTML+CSS for chrome and raster rows, gate pages
python3 -I tools/cv-corpus/cvgen.py tools/cv-corpus/content tools/cv-corpus/matrix.json "$B"

# 2. LibreOffice rows
$LO --convert-to pdf --outdir "$S" "$B/CV05.fodt"
$LO --convert-to "docx:MS Word 2007 XML" --outdir "$S" "$B"/CV1[2-5].fodt
$LO --convert-to odt --outdir "$S" "$B"/CV1[7-9].fodt "$B/CV20.fodt"

# 3. Chromium rows (CSS columns and grid), printed to PDF by the pinned Playwright browser; Author and Title set
for n in 01 02 03 04 06; do
  $PW pdf --paper-format=A4 "file://$PWD/$B/CV$n.html" "$S/CV$n.pdf"
done
$PW pdf --paper-format=A4 "file://$PWD/$B/ADV01.html" "$S/adversarial/ADV01-injection.pdf"
$PY -I tools/cv-corpus/pdfmeta.py tools/cv-corpus/content "$S"

# 4. the python-docx row
$PY -I tools/cv-corpus/docx16.py tools/cv-corpus/content/CV16.json "$S/CV16.docx"

# 5. image-only rows CV07..CV11: clean 300 DPI rendering of the source pages, wrapped losslessly (no degradation)
for n in 07 08 09 10 11; do
  $PW pdf --paper-format=A4 "file://$PWD/$B/CV$n.html" "$B/CV$n.src.pdf"
  pdftoppm -r 300 -png "$B/CV$n.src.pdf" "$B/raster/CV$n"
  /tmp/cv-venv/bin/img2pdf "$B/raster/CV$n"-*.png -o "$S/CV$n.pdf"
done

# 6. gate fixtures (clean exports at a low resolution or small font; not scan simulation, DEC-DATA)
for g in 7pt 10pt photo dot; do $PW pdf --paper-format=A4 "file://$PWD/$B/gate-$g.html" "$B/gate-$g.src.pdf"; done
pdftoppm -r 72 -png "$B/gate-7pt.src.pdf" "$B/raster/gate-lowdpi-7pt"
/tmp/cv-venv/bin/img2pdf "$B/raster/gate-lowdpi-7pt"-*.png -o "$S/gate/gate-lowdpi-7pt.pdf"
pdftoppm -r 72 -png "$B/gate-10pt.src.pdf" "$B/raster/gate-borderline"
/tmp/cv-venv/bin/img2pdf "$B/raster/gate-borderline"-*.png -o "$S/gate/gate-borderline-72dpi-10pt.pdf"
pdftoppm -r 300 -png "$B/gate-photo.src.pdf" "$B/raster/gate-photo"
/tmp/cv-venv/bin/img2pdf "$B/raster/gate-photo"-*.png -o "$S/gate/gate-photo-only.pdf"
pdftoppm -r 300 -png "$B/gate-dot.src.pdf" "$B/raster/gate-dot"
/tmp/cv-venv/bin/img2pdf "$B/raster/gate-dot"-*.png -o "$S/gate/gate-near-blank.pdf"
pdftoppm -r 300 -png -f 2 -l 2 "$S/CV06.pdf" "$B/raster/CV06-p2"
/tmp/cv-venv/bin/img2pdf "$B/raster/CV06-p2"-*.png -o "$B/CV06-p2-image.pdf"
qpdf --empty --pages "$S/CV06.pdf" 1 "$B/CV06-p2-image.pdf" 1 -- "$S/gate/gate-mixed.pdf"

# 7. negative fixtures
cp "$S/CV12.docx" "$S/negative/docx-renamed.pdf"
pdftoppm -r 100 -png -singlefile "$S/CV01.pdf" "$S/negative/cv"
pdftotext "$S/CV01.pdf" "$S/negative/cv.txt"
$LO --convert-to rtf --outdir "$B/neg" "$B/CV12.fodt" && mv "$B/neg/CV12.rtf" "$S/negative/cv.rtf"
$LO --convert-to doc --outdir "$B/neg" "$B/CV12.fodt" && mv "$B/neg/CV12.doc" "$S/negative/legacy.doc"
$LO --convert-to docm --outdir "$B/neg" "$B/CV12.fodt" && mv "$B/neg/CV12.docm" "$S/negative/macro.docm"
$LO --convert-to dotx --outdir "$B/neg" "$B/CV12.fodt" && mv "$B/neg/CV12.dotx" "$S/negative/template.dotx"
/tmp/cv-venv/bin/msoffcrypto-tool -e -p secret "$S/CV12.docx" "$S/negative/password-protected.docx"
{ head -c 600 /dev/urandom | tr -d '%'; cat "$S/CV01.pdf"; } > "$S/negative/junk-before-header.pdf"
$PY -I tools/cv-corpus/docx16.py --image-only "$B/raster/CV07-1.png" "$S/negative/image-only.docx"
# encrypted.odt (testODTEncrypted.odt) and adversarial/testWORD_sdtInTextBox.docx are copied from the Apache Tika
# test corpus (Apache License 2.0) with a licence note in NOTICE.md of their folder; they are not regenerated here.

# 8. the manifest, then the checks
python3 -I tools/cv-corpus/manifest.py tools/cv-corpus/content tools/cv-corpus/matrix.json "$S" > "$S/manifest.json.new"
mv "$S/manifest.json.new" "$S/manifest.json"
python3 -I tools/cv-corpus/labels.py tools/cv-corpus/content "$S/manifest.json" data/labels/ranking-labels.json
python3 -I tools/cv-corpus/validate.py "$S"
