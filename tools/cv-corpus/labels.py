#!/usr/bin/env python3
"""Writes the content-derived parts of data/labels/ranking-labels.json (spec 18.10.4): per SC-7 group the intended
Weighted Skill Match score of every CV ("intent", from its content file) and the frozen hash of every labelled CV
("cvHashes", from the manifest). Gold ranks and annotator rankings are never written here; validate.py checks that
the gold ranks agree with the content files.

Usage: python3 -I tools/cv-corpus/labels.py <content dir> <data/samples/manifest.json> <data/labels/ranking-labels.json>
"""
import json
import sys
from pathlib import Path


def main(argv):
    if len(argv) != 4:
        raise SystemExit(__doc__)
    content, manifest, labels_path = Path(argv[1]), Path(argv[2]), Path(argv[3])
    cvs = {c["id"]: c for c in (json.loads(p.read_text(encoding="utf-8")) for p in content.glob("CV*.json"))}
    hashes = {e["id"]: e["sha256"] for e in json.loads(manifest.read_text(encoding="utf-8"))["cvs"]}
    labels = json.loads(labels_path.read_text(encoding="utf-8"))
    for group in labels["groups"]:
        group["intent"] = {cid: cvs[cid]["intent"] for cid in group["cvs"]}
        group["cvHashes"] = {cid: hashes[cid] for cid in group["cvs"]}
    labels_path.write_text(json.dumps(labels, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"{labels_path}: intent and cvHashes written for {len(labels['groups'])} groups")


if __name__ == "__main__":
    main(sys.argv)
