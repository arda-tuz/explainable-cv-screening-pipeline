#!/usr/bin/env python3
"""bil482-update-spec: the GitHub issues of the ECSP work packages, generated from docs/bil482-spec.md and
docs/responsibilities.md and kept in step with both documents in both directions.

  status [--ref REF]                          compare the documents with the live issues
  diff KEY [--ref REF]                        edits made on GitHub (located in the specification) and pending updates
  apply [KEY ...] [--ref REF] [--accept-edits] [--create] [--dry-run]
                                              write the generated content to the issues
  render [KEY ...] [--ref REF] [--out DIR]    write the generated issues to files
  check [--ref REF]                           consistency of the work split with the specification

KEY is a work-package id (AR1-SHELL), READ-FIRST, INDEX or an issue number (12 or #12).
REF is a git ref (default origin/main, fetched first) or WORKTREE (the files on disk; for previews).
Needs Python 3.10+, git and the GitHub CLI (gh) logged in with write access to the repository.
"""
from __future__ import annotations

import argparse
import collections
import dataclasses
import difflib
import hashlib
import json
import os
import re
import subprocess
import sys
import tempfile
import time

SPEC_PATH = 'docs/bil482-spec.md'
RESP_PATH = 'docs/responsibilities.md'
SCRIPT_PATH = '.claude/skills/bil482-update-spec/scripts/ecsp_issues.py'
MIRROR_PATH = '.agents/skills/bil482-update-spec/scripts/ecsp_issues.py'
PART_MAX = 62000                      # GitHub accepts 65,536 characters per description or comment
ZW = '​'                         # breaks @mentions and #references inside quoted document text
MARKER = re.compile(r'^<!-- bil482-update-spec key=(?P<key>[A-Z0-9-]+) part=(?P<part>\d+)/(?P<parts>\d+) '
                    r'ref=(?P<ref>[0-9a-f]{40}|WORKTREE) hash=(?P<hash>[0-9a-f]{20}) -->$')
READ_FIRST, INDEX = 'READ-FIRST', 'INDEX'
PLANNING_LABEL = 'planning'
LABELS = {
    'work-package': ('0e8a16', 'One work package of docs/responsibilities.md'),
    'planning': ('5319e7', 'Rules and index of the work plan'),
    'sprint-0': ('c2e0c6', 'Kickoff day, Sat 17 Oct'), 'sprint-1': ('bfdadc', 'Sprint S1'), 'sprint-2': ('bfd4f2', 'Sprint S2'),
    'sprint-3': ('d4c5f9', 'Sprint S3'), 'sprint-4': ('fef2c0', 'Sprint S4'),
    'kind:code': ('1d76db', 'Backend code'), 'kind:frontend': ('fbca04', 'Front-end code'),
    'kind:e2e-tests': ('d93f0b', 'End-to-end scenarios'), 'kind:test-data': ('c5def5', 'Test data'),
    'planned-sequencing': ('b60205', 'Planned same-day hand-over (rule GR-3)'),
    'change-request': ('e99695', 'Change request of 0.12.6'),
}
RATE_LIMITED = re.compile(r'rate limit|abuse|secondary|HTTP 429', re.I)
TRANSIENT = re.compile(r'unexpected end of JSON input|unexpected EOF|connection reset|timed? ?out|HTTP 50[0234]|TLS handshake', re.I)
KIND_LABEL = {'code': 'kind:code', 'front-end': 'kind:frontend', 'E2E tests': 'kind:e2e-tests', 'test data': 'kind:test-data'}
MANAGED_LABEL = re.compile(r'^(work-package|planning|sprint-\d|kind:.*|planned-sequencing)$')

# ---------------------------------------------------------------- specification structure the excerpts rely on
BASE_PKG = 'tr.edu.etu.singleton.ecsp'
DECL = re.compile(r'^(?:public |protected |private |)(?:(?:abstract|final|sealed|non-sealed|static|strictfp)\s+)*'
                  r'(?:class|interface|enum|record|@interface)\s+(\w+)')
DOC_LINE = re.compile(r'^(\s*/\*\*|\s*\*|\s*//|@\w)')
DOC_OR_BLANK = re.compile(r'^(\s*/\*\*|\s*\*|\s*//|@\w|\s*$)')
NO_PACKAGE_BLOCKS = [  # Java blocks without a package line: (heading prefix, n-th Java block after it, package)
    ('15.4.1 ', 0, 'api'), ('15.4.1 ', 1, 'api'), ('15.4.2 ', 0, 'api'), ('15.4.2 ', 1, 'api'), ('15.6 ', 0, 'api'),
    ('17.2.3 ', 0, 'infrastructure.config.security'), ('17.2.3 ', 1, 'infrastructure.config.security'),
    ('17.2.3 ', 2, 'infrastructure.config.security'), ('17.3.5 ', 0, 'infrastructure.config.logging')]
SECTION4_ONLY = [('4.8', 'MementoCodec', 'profile')]       # code that exists only in the pattern catalogue
# sections shared by many work packages; each work package gets its own items of them
ITEM_ROOTS = ('2.7.4', '3.4', '3.5', '3.6', '13.5', '15.4', '15.5', '15.10', '18.4', '18.5', '18.7')
E2E_SUPPORT = ('18.1.2', '18.2.2', '18.2.3', '18.2.4', '18.2.5', '18.3.5', '18.3.6', '18.3.7', '18.10.1')
CLASS_SECTIONS = {'ConfigurationFailFastTest': ('17.1.10',), 'OpenApiContractTest': ('16.4.1',)}
ENGLISH_CVS = '**All CVs are English.** Every CV created or used for this project is English, always, also in tests, fixtures, demos and manual tries (GR-13, OD-9).'
PROJECT_RULES = ('17.5.6', '17.5.7', '17.7.1', '17.7.3', '17.8.1', '17.8.2', '17.9')   # READ FIRST only
PROJECT_CHAPTERS = ('0', '1', '19')
EXTRA_READ_FIRST = ('0.8',)                                   # J-rules, cited by the Definition of Done
READ_FIRST_ONLY = ('4.30',)        # with the decision logs ("n.0 Decisions taken in this section"): rationale, not repeated per issue
COMMON_NAMES = {'ApplicationId', 'ApplicationStatus', 'PostingId', 'Invariants', 'Decimals', 'ReviewReason', 'Verdict', 'StageStatus'}
AC_ID = re.compile(r'^\| ((?:AC-[\w.-]+)|(?:[A-Z]{2,}(?:-[A-Z]+)?-AC-\d+)|(?:[A-Z]{2,}-AC-\d+)) \|')


def natkey(s):
    return [int(x) if x.isdigit() else x for x in re.split(r'(\d+)', s)]


def under(num, root):
    return num == root or num.startswith(root + '.')


def e2e_tag(n):
    return f'E2E-{n:02d}'


# ================================================================ process helpers
def run(args, cwd=None, stdin=None, check=True):
    p = subprocess.run(args, cwd=cwd, input=stdin, capture_output=True, text=True, encoding='utf-8')
    if check and p.returncode != 0:
        sys.exit(f'error: {" ".join(args[:3])} failed:\n{(p.stderr or p.stdout).strip()}')
    return p


def repo_root():
    return run(['git', 'rev-parse', '--show-toplevel']).stdout.strip()


@dataclasses.dataclass
class Sources:
    spec: str
    resp: str
    ref: str                       # commit id, or WORKTREE


def load_sources(root, ref):
    if ref == 'WORKTREE':
        def read(p):
            with open(os.path.join(root, p), encoding='utf-8') as f:
                return f.read()
        return Sources(read(SPEC_PATH), read(RESP_PATH), 'WORKTREE')
    if ref.startswith('origin/'):
        run(['git', 'fetch', '--quiet', 'origin'], cwd=root)
    sha = run(['git', 'rev-parse', '--verify', '--quiet', ref + '^{commit}'], cwd=root).stdout.strip()
    return Sources(run(['git', 'show', f'{sha}:{SPEC_PATH}'], cwd=root).stdout,
                   run(['git', 'show', f'{sha}:{RESP_PATH}'], cwd=root).stdout, sha)


# ================================================================ specification index
class Spec:
    def __init__(self, text):
        self.L = L = text.split('\n')
        n = len(L)
        self.fence, self.blocks = [False] * n, []
        inside, cur = False, None
        for i, line in enumerate(L):
            if line.startswith('```'):
                if inside:
                    cur['end'] = i
                    self.blocks.append(cur)
                else:
                    cur = {'start': i, 'lang': line[3:].strip().lower() or 'text'}
                inside = not inside
                self.fence[i] = True
                continue
            self.fence[i] = inside
        self.heads = []                                        # (line, level, number or None, title)
        for i, line in enumerate(L):
            m = None if self.fence[i] else re.match(r'^(#{2,6}) (.*)$', line)
            if m:
                title = m.group(2).strip()
                num = re.match(r'^(\d+(?:\.\d+)*)\b', title)
                self.heads.append((i, len(m.group(1)), num.group(1) if num else None, title))
        self.head_index = {}
        for k, h in enumerate(self.heads):
            if h[2] and h[2] not in self.head_index:
                self.head_index[h[2]] = k
        self.numbered_at, cur, j = [None] * n, None, 0
        numbered = [h for h in self.heads if h[2]]
        for i in range(n):
            while j < len(numbered) and numbered[j][0] <= i:
                cur, j = numbered[j], j + 1
            self.numbered_at[i] = cur
        m = re.search(r'^\| Version \| ([\d.]+) \|', text, re.M)
        self.version = m.group(1) if m else '?'
        self._types()
        self._inventory()
        self._facade()
        self._endpoints()
        self._evidence()
        self._e2e()
        self.ac_rows = [(i, AC_ID.match(line).group(1), line) for i, line in enumerate(L)
                        if not self.fence[i] and AC_ID.match(line)]

    # ---- sections
    def _range_at(self, k):
        i, lev = self.heads[k][0], self.heads[k][1]
        for j in range(k + 1, len(self.heads)):
            if self.heads[j][1] <= lev:
                return i, self.heads[j][0]
        return i, len(self.L)

    def range(self, num):
        if num in self.head_index:
            return self._range_at(self.head_index[num])
        return None

    def range_by_title(self, prefix):
        for k, h in enumerate(self.heads):
            if h[3].startswith(prefix):
                return self._range_at(k)
        return None

    def title(self, num):
        k = self.head_index.get(num)
        return self.heads[k][3] if k is not None else num

    def text(self, rng):
        return '\n'.join(self.L[rng[0]:rng[1]]).rstrip()

    def section_of(self, line):
        h = self.numbered_at[line]
        return h[2] if h else None

    def table_header(self, i):
        k = i
        while k > 0 and self.L[k - 1].startswith('|'):
            k -= 1
        return self.L[k:k + 2]

    # ---- types and their normative code
    def _pkg(self, b):
        for line in self.L[b['start'] + 1:b['end']]:
            m = re.match(r'^package ([\w.]+);', line)
            if m:
                p = m.group(1)
                return 'root' if p == BASE_PKG else p[len(BASE_PKG) + 1:] if p.startswith(BASE_PKG + '.') else p
        return None

    def _nth_java_block(self, prefix, nth):
        hs = [h for h in self.heads if h[3].startswith(prefix)]
        if not hs:
            return None
        bl = [b for b in self.blocks if b['start'] > hs[0][0] and b['lang'] == 'java']
        return bl[nth] if len(bl) > nth else None

    def _types(self):
        L = self.L
        self.type_code, sec4 = collections.defaultdict(list), collections.defaultdict(list)

        def add(b, pkg, only=None):
            decls = [i for i in range(b['start'] + 1, b['end']) if DECL.match(L[i])]
            for k, i in enumerate(decls):
                name = DECL.match(L[i]).group(1)
                if only and name not in only:
                    continue
                s = i
                while s - 1 > b['start'] and DOC_LINE.match(L[s - 1]) and not DECL.match(L[s - 1]):
                    s -= 1
                e = decls[k + 1] if k + 1 < len(decls) else b['end']
                if k + 1 < len(decls):
                    while e - 1 > s and DOC_OR_BLANK.match(L[e - 1]):
                        e -= 1
                sec = self.section_of(b['start']) or ''
                (sec4 if sec.split('.')[0] == '4' else self.type_code)[f'{pkg}.{name}'].append((b, s, e))
        for b in self.blocks:
            if b['lang'] == 'java' and self._pkg(b):
                add(b, self._pkg(b))
        for prefix, nth, pkg in NO_PACKAGE_BLOCKS:
            b = self._nth_java_block(prefix, nth)
            if b:
                add(b, pkg)
        for num, name, pkg in SECTION4_ONLY:
            r = self.range(num)
            for b in self.blocks:
                if r and b['lang'] == 'java' and r[0] < b['start'] < r[1] and any(name in L[x] for x in range(b['start'], b['end'])):
                    add(b, pkg, only={name})
        for k, v in sec4.items():
            self.type_code.setdefault(k, v)

    def block_header(self, b):
        hdr = []
        for line in self.L[b['start'] + 1:b['end']]:
            if re.match(r'^(package |import )', line) or (hdr and line.strip() == ''):
                hdr.append(line)
            elif hdr or line.strip():
                break
        while hdr and not hdr[-1].strip():
            hdr.pop()
        return hdr

    # ---- 3.4 class inventory
    def _inventory(self):
        self.inv = {}
        r = self.range('3.4')
        module = pkg = None
        for i in range(*r):
            line = self.L[i]
            m = re.match(r'^#### 3\.4\.\d+ (ecsp-[a-z]+)', line)
            if m:
                module = m.group(1)
                continue
            m = re.match(r'^\*\*`([^`]+)`\*\*', line)
            if m:
                pkg = m.group(1)
                continue
            if line.startswith('| ') and not re.match(r'^\| (Type|Package) \|', line) and not line.startswith('|---'):
                cells = [c.strip() for c in line.strip()[1:-1].split(' | ')]
                if module == 'ecsp-app' and len(cells) >= 6:
                    p, typ, rest = cells[0].strip('`'), cells[1], cells[2:]
                else:
                    p, typ, rest = pkg, cells[0], cells[1:]
                for name in re.findall(r'`([A-Za-z0-9_.<>]+)`', typ):
                    self.inv.setdefault((p, name.split('.')[0].split('<')[0]), dict(
                        kind=rest[0] if rest else '', role=rest[1] if len(rest) > 1 else '',
                        resp=' | '.join(rest[2:-1]) if len(rest) > 3 else (rest[2] if len(rest) > 2 else ''),
                        spec=rest[-1] if rest else '', line=i))

    def inv_row(self, key):
        p, n = key.rsplit('.', 1)
        if (p, n) in self.inv:
            return self.inv[(p, n)]
        return next((v for (pp, nn), v in self.inv.items() if nn == n), None)

    # ---- 13.5 ScreeningService
    def _facade(self):
        L = self.L
        self.f_rows = {}
        for i in range(*self.range('13.5.1')):
            m = re.match(r'^\| (F\d+) \|', L[i])
            if m:
                self.f_rows[m.group(1)] = i
        r = self.range('13.5.2')
        self.ss_block = next(b for b in self.blocks if r[0] < b['start'] < r[1] and b['lang'] == 'java')
        member = re.compile(r'^    (public|private|static|record|final|/\*\*|// =)')
        lines = range(self.ss_block['start'] + 1, self.ss_block['end'])
        starts = [i for i in lines if member.match(L[i])]
        slices = [(s, starts[k + 1] if k + 1 < len(starts) else self.ss_block['end']) for k, s in enumerate(starts)]
        self.ss_methods, pending = collections.defaultdict(list), None
        for s, e in slices:
            if L[s].strip().startswith('/**'):
                pending = s
                continue
            m = re.match(r'^    (?:public|private)[^=;(]*?\b(\w+)\(', L[s])
            start, pending = (pending if pending is not None else s), None
            if m and '(' in L[s]:
                self.ss_methods[m.group(1)].append((start, e))
        self.f_name = {f: re.search(r'(\w+)\(', re.findall(r'`([^`]+)`', L[i])[0]).group(1) for f, i in self.f_rows.items()}
        self.private = {n for n, sl in self.ss_methods.items()
                        if any(L[s].strip().startswith('private') or L[s + 1].strip().startswith('private') for s, e in sl)}
        ctor = next(i for i in lines if re.match(r'^    public ScreeningService\(', L[i]))
        self.ss_ctor_end = next(e for s, e in slices if s == ctor)

    def helpers_of(self, names):
        seen, todo = set(), list(names)
        while todo:
            for s, e in self.ss_methods.get(todo.pop(), []):
                txt = '\n'.join(self.L[s:e])
                for h in sorted(self.private):
                    if h not in seen and h not in names and re.search(r'\b' + h + r'\(', txt):
                        seen.add(h)
                        todo.append(h)
        return seen

    # ---- 15.5 endpoints and 15.10 controllers
    def _endpoints(self):
        L = self.L
        self.ep = {}
        for i in range(*self.range('15.5.0')):
            m = re.match(r'^\| (15\.5\.\d+) \| (\w+) \| `([^`]+)` \| `(\w+)` \| `([\w.]+)` \|', L[i])
            if m:
                self.ep[m.group(4)] = dict(sub=m.group(1), method=m.group(2), path=m.group(3),
                                           ctl=m.group(5).split('.')[0], cm=m.group(5).split('.')[1], line=i)
        r = self.range('15.10')
        self.ctl_blocks = [b for b in self.blocks if r[0] < b['start'] < r[1] and b['lang'] == 'java']

    def controller(self, name):
        L = self.L
        for b in self.ctl_blocks:
            for i in range(b['start'] + 1, b['end']):
                if re.match(r'^(?:public |)(?:final )?class ' + name + r'\b', L[i]):
                    k = i
                    while k - 1 > b['start'] and DOC_LINE.match(L[k - 1]):
                        k -= 1
                    j = i + 1
                    while j < b['end'] and not DECL.match(L[j]):
                        j += 1
                    while j - 1 > i and DOC_OR_BLANK.match(L[j - 1]) and j < b['end']:
                        j -= 1
                    return k, j
        return None

    # ---- pattern evidence: 3.6 ArchUnit, 2.7.4 negative compile cases, 18.7 L3 classes, 18.1.3 test inventory
    def _evidence(self):
        L = self.L
        self.a_rows = {}
        for i in range(*self.range('3.6.1')):
            m = re.match(r'^\| (A\d+) \|', L[i])
            if m:
                self.a_rows[m.group(1)] = i
        r = self.range('3.6.2')
        self.arch_block = next(b for b in self.blocks if r[0] < b['start'] < r[1] and b['lang'] == 'java')
        self.nc_rows = {}
        for i in range(*self.range('2.7.4')):
            m = re.match(r'^\| (NC-\d+) \|', L[i])
            if m:
                self.nc_rows[m.group(1)] = i
        self.l3_rows = {}
        for sub in ('18.7.1', '18.7.2', '18.7.3'):
            for i in range(*self.range(sub)):
                m = re.match(r'^\| `(\w+)`', L[i])
                if m:
                    self.l3_rows[m.group(1)] = i
        r, first = self.range('18.7'), self.range('18.7.1')
        self.l3_rules = self.text((r[0], first[0]))
        self.inv18 = {}
        for i in range(*self.range('18.1.3')):
            if L[i].startswith('| `'):
                for c in re.findall(r'`(\w+)`', L[i].split(' | ')[0]):
                    self.inv18[c] = i

    def rule_field(self, name):
        L, b = self.L, self.arch_block
        for i in range(b['start'], b['end']):
            if re.search(r'ArchRule ' + name + r' =', L[i]):
                k = i
                while k - 1 > b['start'] and re.match(r'^\s*//', L[k - 1]):
                    k -= 1
                j = i
                while j < b['end'] and not L[j].rstrip().endswith(';'):
                    j += 1
                return '\n'.join(L[k:j + 1])
        return None

    # ---- 18.4 / 18.5 scenarios
    def _e2e(self):
        L = self.L
        self.e2e_sub, self.e2e_row = {}, {}
        for k, (i, lev, num, t) in enumerate(self.heads):
            m = re.match(r'^E2E-(\d+) ', t)
            if m and num is None:
                self.e2e_sub[int(m.group(1))] = (i, self.heads[k + 1][0] if k + 1 < len(self.heads) else len(L))
        for root in ('18.4', '18.5'):
            for i in range(*self.range(root)):
                m = None if self.fence[i] else re.match(r'^\| E2E-(\d+) \|', L[i])
                if m:
                    self.e2e_row.setdefault(int(m.group(1)), i)

    def e2e_method(self, n):
        if n in self.e2e_sub:
            m = re.search(r'\| Methods? \| (.+?) \|', self.text(self.e2e_sub[n]))
            return m.group(1) if m else ''
        if n in self.e2e_row:
            cells = [c.strip() for c in self.L[self.e2e_row[n]].strip()[1:-1].split(' | ')]
            return cells[1] if len(cells) > 1 else ''
        return ''

    def c2_command(self):
        for i in range(*self.range('2.9.1')):
            if self.L[i].startswith('| C2 |'):
                return re.findall(r'`([^`]+)`', self.L[i])[0]
        return None


# ================================================================ work split (docs/responsibilities.md)
@dataclasses.dataclass
class WorkPackage:
    id: str
    title: str
    sprint: int
    owner: str = ''
    deadline: str = ''
    effort: int = 0
    kind: str = 'code'
    delivers: str = ''
    types: list = dataclasses.field(default_factory=list)
    members: list = dataclasses.field(default_factory=list)
    l3: list = dataclasses.field(default_factory=list)
    nc: list = dataclasses.field(default_factory=list)
    arch: list = dataclasses.field(default_factory=list)
    e2e: list = dataclasses.field(default_factory=list)       # (class, count, mode, ids or None)
    files: list = dataclasses.field(default_factory=list)
    spec: list = dataclasses.field(default_factory=list)
    uses: list = dataclasses.field(default_factory=list)
    used_by: list = dataclasses.field(default_factory=list)


class Plan:
    def __init__(self, text):
        self.L = L = text.split('\n')
        m = re.search(r'^Version ([\d.]+),', text, re.M)
        self.version = m.group(1) if m else '?'
        self.parts = {}
        heads = [(i, int(re.match(r'^## Part (\d+)\.', l).group(1))) for i, l in enumerate(L) if re.match(r'^## Part \d+\.', l)]
        for k, (i, n) in enumerate(heads):
            self.parts[n] = (i, heads[k + 1][0] if k + 1 < len(heads) else len(L))
        self.members = {}
        for line in self.lines(3):
            m = re.match(r'^\| ([^|]+) \| (\w+) \| `([\w-]+)` \|$', line)
            if m:
                self.members[m.group(2)] = dict(full=m.group(1).strip(), login=m.group(3))
        self.sprints = {}
        for line in self.lines(4):
            m = re.match(r'^### 4\.\d+ S(\d) - (.+) \((.+)\)$', line)
            if m:
                self.sprints[int(m.group(1))] = dict(name=m.group(2), dates=m.group(3))
        m = re.search(r'^Target: (\d+) EP per working day', text, re.M)
        self.ep_per_day = int(m.group(1)) if m else 0
        self.wps = self._wps()
        self.e2e_ids = {}
        for line in self.lines(7):
            m = re.match(r'^\| `(\w+)` \| (\w+) \| (\d+) \| ([^|]*) \|', line)
            if m:
                self.e2e_ids[m.group(1)] = [int(x) for x in re.findall(r'E2E-(\d+)', m.group(4))]
        self.coverage = {}
        for line in self.lines(9):
            m = re.match(r'^\| ([\d.]+X?) \| (.*) \| ([^|]+) \|$', line)
            if m:
                self.coverage[m.group(1)] = dict(title=m.group(2), who=[x.strip() for x in m.group(3).split(',')])
        self.dod, self.dod_extra = [], []
        sec, extra = self.subsection(1, '### 1.2'), False
        for line in sec:
            m = re.match(r'^\| (DoD-\d+) \| (.*) \| (.*) \|$', line)
            if m:
                self.dod.append((m.group(1), m.group(2), m.group(3)))
            if line.startswith('Extra items by kind'):
                extra = True
            if extra and line.startswith('|'):
                self.dod_extra.append(line)

    def lines(self, part):
        s, e = self.parts.get(part, (0, 0))
        return self.L[s:e]

    def subsection(self, part, prefix):
        out, on = [], False
        for line in self.lines(part):
            if line.startswith('### '):
                on = line.startswith(prefix)
                continue
            if on:
                out.append(line)
        return out

    def part_text(self, part, drop_heading=True):
        lines = self.lines(part)
        return '\n'.join(lines[1:] if drop_heading else lines).strip()

    def _wps(self):
        wps, cur, sprint = collections.OrderedDict(), None, None
        for line in self.lines(5):
            m = re.match(r'^### 5\.\d+ S(\d)', line)
            if m:
                sprint = int(m.group(1))
                continue
            m = re.match(r'^#### ([A-Z]{2}\d-[A-Z0-9-]+) - (.+)$', line)
            if m:
                cur = wps[m.group(1)] = WorkPackage(m.group(1), m.group(2).strip(), sprint)
                continue
            m = re.match(r'^- \*\*([^*]+?)(?: \([^)]*\))?:\*\* (.*)$', line)
            if not (cur and m):
                continue
            field, value = m.group(1), m.group(2).strip()
            items = lambda v: [x.strip() for x in v.rstrip('.').split(', ') if x.strip()]
            if field == 'Owner':
                o = re.match(r'^(\w+)\. \*\*Deadline:\*\* (.+?)\. \*\*Effort:\*\* (\d+) EP\. '
                             r'\*\*Kind:\*\* ([\w -]+?)\.', value)
                if not o:
                    sys.exit(f'error: {RESP_PATH}: owner line of {cur.id} not understood: {line}')
                cur.owner, cur.deadline, cur.effort, cur.kind = o.group(1), o.group(2), int(o.group(3)), o.group(4)
            elif field == 'Delivers':
                cur.delivers = value
            elif field == 'Builds':
                for seg in value.rstrip('.').split('; '):
                    t = re.match(r'^`([\w.]+)` \(all \d+ types?: (.*)\)$', seg) or re.match(r'^`([\w.]+)`: (.*)$', seg)
                    if not t:
                        sys.exit(f'error: {RESP_PATH}: "Builds" of {cur.id} not understood: {seg}')
                    cur.types += [f'{t.group(1)}.{n.strip()}' for n in t.group(2).split(', ')]
            elif field == 'Shared-file parts':
                cur.members = items(value)
            elif field == 'Pattern evidence':
                for seg in value.rstrip('.').split('; '):
                    if seg.startswith('L3 '):
                        cur.l3 += re.findall(r'`(\w+)`', seg)
                    elif seg.startswith('NC '):
                        cur.nc += re.findall(r'NC-\d+', seg)
                    elif seg.startswith('ArchUnit '):
                        cur.arch += re.findall(r'\bA\d+\b', seg)
            elif field == 'E2E':
                for e in re.finditer(r'`(\w+)` (\d+) (written and green|written|made green)(?: \(([^)]*)\))?', value):
                    ids = [int(x) for x in re.findall(r'E2E-(\d+)', e.group(4))] if e.group(4) else None
                    mode = {'written': 'write', 'made green': 'green', 'written and green': 'both'}[e.group(3)]
                    cur.e2e.append((e.group(1), int(e.group(2)), mode, ids))
            elif field == 'Files':
                cur.files = [x.strip() for x in value.rstrip('.').split('; ')]
            elif field == 'Specification':
                cur.spec = items(value)
            elif field == 'Uses':
                cur.uses = items(value)
            elif field == 'Used by':
                cur.used_by = items(value)
        return wps

    def sections_of(self, wp_id):
        return [k for k, v in self.coverage.items() if wp_id in v['who']]

    def wp_count(self, section):
        return sum(1 for x in self.coverage.get(section, {}).get('who', []) if x in self.wps)


# ================================================================ markdown helpers
def sanitize(text):
    """Quoted document text must not mention people or link issues: @name and #123 get a zero-width space."""
    out, infence = [], False
    for line in text.split('\n'):
        if line.startswith('```'):
            infence = not infence
            out.append(line)
            continue
        if infence:
            out.append(line)
            continue
        parts = re.split(r'(`[^`]*`)', line)
        for k in range(0, len(parts), 2):
            p = re.sub(r'(?<![\w/.])@(?=[A-Za-z])', '@' + ZW, parts[k])
            parts[k] = re.sub(r'(?<![\w&])#(?=\d)', '#' + ZW, p)
        out.append(''.join(parts))
    return '\n'.join(out)


def summary_html(s):
    s = sanitize(s).replace('&', '&amp;').replace('<', '&lt;').replace('>', '&gt;')
    return re.sub(r'`([^`]+)`', r'<code>\1</code>', s)


def details(summary, src, md):
    return f'<details><summary>{summary_html(summary)}</summary>\n<!-- src: {src} -->\n\n{md}\n\n</details>'


def fenced(lines, lang='java'):
    return f'```{lang}\n' + '\n'.join(lines) + '\n```'


def split_md(md, limit):
    """Split long markdown at line boundaries; reopen code fences and repeat table headers in the next chunk."""
    chunks, cur, size, fence, table = [], [], 0, None, None
    lines = md.split('\n')
    for k, line in enumerate(lines):
        if size + len(line) + 1 > limit and cur:
            nxt = []
            if fence:
                cur.append('```')
                nxt = [fence]
            elif line.startswith('|') and table:
                nxt = list(table)
            chunks.append(cur)
            cur, size = nxt, sum(len(x) + 1 for x in nxt)
        cur.append(line)
        size += len(line) + 1
        if line.startswith('```'):
            fence = None if fence else line
        elif not fence:
            if line.startswith('|') and (k == 0 or not lines[k - 1].startswith('|')) and k + 1 < len(lines):
                table = (line, lines[k + 1])
            elif not line.startswith('|'):
                table = None
    if cur:
        chunks.append(cur)
    return ['\n'.join(c) for c in chunks]


def normalize(text):
    text = text.replace('\r\n', '\n').replace('\r', '\n')
    text = re.sub(r'^(\s*[-*] )\[[xX]\]', r'\1[ ]', text, flags=re.M)
    return '\n'.join(line.rstrip() for line in text.split('\n')).strip('\n')


def content_hash(text):
    return hashlib.sha256(normalize(text).encode('utf-8')).hexdigest()[:20]


def mark(key, part, parts, ref, content):
    return f'<!-- bil482-update-spec key={key} part={part}/{parts} ref={ref} hash={content_hash(content)} -->\n{content}'


def unmark(text):
    """(marker match or None, content)"""
    text = text.replace('\r\n', '\n')
    first, _, rest = text.partition('\n')
    m = MARKER.match(first.strip())
    return (m, rest) if m else (None, text)


def keep_checks(new, old):
    done = {normalize(l) for l in old.replace('\r\n', '\n').split('\n') if re.match(r'^\s*[-*] \[[xX]\]', l)}
    out = []
    for line in new.split('\n'):
        if re.match(r'^\s*[-*] \[ \]', line) and normalize(line) in done:
            line = re.sub(r'^(\s*[-*] )\[ \]', r'\1[x]', line, count=1)
        out.append(line)
    return '\n'.join(out)


# ================================================================ rendering
@dataclasses.dataclass
class Rendered:
    key: str
    title: str
    labels: list
    assignees: list
    sprint: int | None
    parts: list                    # markdown of the description and of each excerpt comment, without markers


NOTE = ('> [!NOTE]\n'
        '> Generated from `docs/bil482-spec.md` (version {sv}) and `docs/responsibilities.md` (version {pv}) on `main` by the '
        'repository skill `bil482-update-spec`. If this issue and the two documents ever disagree, the documents prevail '
        '(0.5, GR-4). Questions and discussion go into comments. An edit of this description or of an excerpt comment is '
        'carried into the documents by the same skill, which then regenerates every affected issue (GR-12).')


class Renderer:
    def __init__(self, spec, plan, numbers):
        self.S, self.P, self.numbers = spec, plan, numbers

    # ---- references
    def ref(self, key, plain=None):
        n = self.numbers.get(key)
        return f'#{n}' if n else (plain or f'`{key}`')

    def person(self, short):
        m = self.P.members.get(short)
        return f'@{m["login"]} ({m["full"]})' if m else short

    def sprint_text(self, s):
        sp = self.P.sprints.get(s)
        return f'S{s} {sp["name"]} ({sp["dates"]})' if sp else f'S{s}'

    # ---- the excerpts of one work package
    def excerpts(self, wp):
        S, P = self.S, self.P
        own = []                 # full sections of this work package
        for num in P.sections_of(wp.id):
            if num == '4.X':
                continue
            if any(under(num, r) for r in ITEM_ROOTS) and P.wp_count(num) > 1:
                continue
            if S.range(num):
                own.append(num)
        own = sorted({n for n in own if not any(under(n, o) and n != o for o in own)}, key=natkey)
        covered = [S.range(n) for n in own]

        def inside(a, b):
            return any(s <= a and b <= e for s, e in covered)
        code, members, evidence, e2e, sections, rules = [], [], [], [], [], []
        seen = set(own)                                         # sections quoted in full

        def quote(num, summary=None, prefix='Spec'):
            r = S.range(num)
            if not r or num in seen or inside(*r):
                return None
            seen.add(num)
            return (summary or f'{prefix} {S.title(num)}', f'spec {num}', sanitize(S.text(r)))
        # normative code of the types
        by_block = collections.OrderedDict()
        for t in wp.types:
            for b, s, e in S.type_code.get(t, []):
                by_block.setdefault(b['start'], (b, []))[1].append((s, e, t))
        for _, (b, sl) in sorted(by_block.items()):
            if inside(b['start'], b['end']):
                continue
            num = S.section_of(b['start'])
            names = ', '.join(sorted({t.rsplit('.', 1)[1] for _, _, t in sl}))
            decls = sum(1 for i in range(b['start'] + 1, b['end']) if DECL.match(S.L[i]))
            if len({t for _, _, t in sl}) >= decls or decls <= 1:
                body = S.L[b['start'] + 1:b['end']]
            else:
                hdr = S.block_header(b)
                body = hdr + ([''] if hdr else []) + sum(([*S.L[s:e], ''] for s, e, _ in sorted(set(sl))), [])
            code.append((f'Code: {names} (spec {S.title(num)})', f'spec {num} code {names.replace(", ", " ")}', fenced(body, b['lang'])))
        # members of shared files
        fs = [m for m in wp.members if re.match(r'^F\d+$', m)]
        if 'SS:skeleton' in wp.members or fs:
            r = S.range('13.5.1')
            if 'SS:skeleton' in wp.members:
                members.append(('Spec 13.5.1 ScreeningService method table', 'spec 13.5.1', sanitize(S.text(r))))
                members.append(('Code: ScreeningService, complete normative class (spec 13.5.2)', 'spec 13.5.2 code ScreeningService',
                                fenced(S.L[S.ss_block['start'] + 1:S.ss_block['end']])))
            else:
                rows = [S.L[S.f_rows[f]] for f in sorted(fs, key=natkey)]
                members.append((f'Spec 13.5.1 ScreeningService method table: rows {", ".join(fs)}', f'spec 13.5.1 {" ".join(fs)}',
                                sanitize('\n'.join(S.table_header(S.f_rows[fs[0]]) + rows))))
                names = [S.f_name[f] for f in fs]
                sel = sorted({x for n in names + sorted(S.helpers_of(set(names))) for x in S.ss_methods.get(n, [])})
                body = (S.L[S.ss_block['start'] + 1:S.ss_ctor_end] + ['', '    // ... methods of other work packages ...', '']
                        + sum((S.L[s:e] for s, e in sel), []) + ['}'])
                members.append((f'Code: ScreeningService skeleton with {", ".join(fs)} and the private helpers they call (spec 13.5.2)',
                                f'spec 13.5.2 code ScreeningService {" ".join(fs)}', fenced(body)))
        eps = [m[3:] for m in wp.members if m.startswith('EP:')]
        if eps:
            rows = [S.L[S.ep[o]['line']] for o in eps]
            members.append((f'Spec 15.5.0 endpoint overview: {", ".join(eps)}', f'spec 15.5.0 {" ".join(eps)}',
                            sanitize('\n'.join(S.table_header(S.ep[eps[0]]['line']) + rows))))
            for o in eps:
                q = quote(S.ep[o]['sub'])
                if q:
                    members.append(q)
            for c in sorted({S.ep[o]['ctl'] for o in eps}):
                cs = S.controller(c)
                if cs and f'api.{c}' not in wp.types:
                    members.append((f'Code: {c}, complete normative class (spec 15.10; you add only your endpoints)',
                                    f'spec 15.10 code {c}', fenced(S.L[cs[0]:cs[1]])))
        wanted = []
        if any(m.startswith('ASM:') for m in wp.members):
            wanted.append('3.5.2')
            if 'ASM:skeleton' in wp.members or 'ASM:7' in wp.members:
                wanted += ['3.5.1', '3.5.3', '3.5.5']
        if any(m.startswith('CFG:') for m in wp.members):
            wanted.append('3.5.4')
        if any(t.startswith('api.') and t.endswith('Dto') for t in wp.types):
            wanted += ['15.2', '15.4.3']
        for num in sorted(dict.fromkeys(wanted), key=natkey):
            q = quote(num)
            if q:
                members.append(q)
        # pattern evidence
        if wp.l3:
            rows = [S.L[S.l3_rows[c]] for c in wp.l3 if c in S.l3_rows]
            evidence.append(('Spec 18.7 pattern-demonstration rules and your L3 classes', 'spec 18.7 ' + ' '.join(wp.l3),
                             sanitize(S.l3_rules + '\n\n' + '\n'.join(S.table_header(S.l3_rows[wp.l3[0]]) + rows))))
        if wp.nc:
            for num in ('2.7.4', '18.7.4'):
                q = quote(num)
                if q:
                    evidence.append(q)
        if wp.arch and '3.6' not in own:
            ids = sorted(wp.arch, key=natkey)
            rows = [S.L[S.a_rows[a]] for a in ids if a in S.a_rows]
            fields = []
            for a in ids:
                for n in re.findall(r'`(\w+)`', S.L[S.a_rows[a]].split(' | ')[1]):
                    f = S.rule_field(n)
                    if f:
                        fields.append(f)
            evidence.append((f'Spec 3.6.1 and 3.6.2: ArchUnit rules {", ".join(ids)} (table rows and rule fields)', f'spec 3.6 {" ".join(ids)}',
                             sanitize('\n'.join(S.table_header(S.a_rows[ids[0]]) + rows)) + '\n\n' + fenced(fields)))
        # end-to-end scenarios
        if wp.e2e:
            classes = list(dict.fromkeys(c for c, n, m, ids in wp.e2e))
            rows = [S.L[S.inv18[c]] for c in classes if c in S.inv18]
            if rows:
                first = S.inv18[next(c for c in classes if c in S.inv18)]
                e2e.append(('Spec 18.1.3 test inventory: your classes', 'spec 18.1.3 ' + ' '.join(classes),
                            sanitize('\n'.join(S.table_header(first) + rows))))
            for c in classes:
                ids = self.e2e_ids_of(wp, c)
                subs, tables = [], collections.OrderedDict()
                for n in ids:
                    if n in S.e2e_sub:
                        subs.append(S.text(S.e2e_sub[n]))
                    elif n in S.e2e_row:
                        i = S.e2e_row[n]
                        tables.setdefault(S.section_of(i), (S.table_header(i), []))[1].append(S.L[i])
                txt = subs + [f'#### {S.title(num)}\n\n' + '\n'.join(hdr + rws) for num, (hdr, rws) in tables.items()]
                if txt:
                    e2e.append((f'Spec 18.4 / 18.5 scenarios of `{c}`', f'spec 18.4 18.5 {c} ' + ' '.join(e2e_tag(n) for n in ids),
                                sanitize('\n\n'.join(txt))))
                for num in CLASS_SECTIONS.get(c, ()):
                    q = quote(num)
                    if q:
                        e2e.append(q)
            for num in E2E_SUPPORT:
                q = quote(num, prefix='E2E test support: spec')
                if q:
                    e2e.append(q)
        # the sections of this work package, complete
        for num in own:
            sections.append((f'Spec {S.title(num)}', f'spec {num}', sanitize(S.text(S.range(num)))))
        # binding rules of the chapters this work package works in
        chapters = {n.split('.')[0] for n in P.sections_of(wp.id) if n[0].isdigit()}
        chapters |= {S.section_of(b['start']).split('.')[0] for t in wp.types for b, s, e in S.type_code.get(t, []) if S.section_of(b['start'])}
        chapters.discard('18')
        if wp.e2e:
            chapters.add('18')
        if any((S.inv_row(t) or {}).get('role', '-') not in ('-', '') for t in wp.types):
            chapters.add('4')
        extra = {'18.8'} if wp.arch else set()
        for num in self.chapter_rules():
            if num.split('.')[0] in chapters or num in extra:
                q = quote(num, prefix=f'Binding rules of chapter {num.split(".")[0]}: spec')
                if q:
                    rules.append(q)
        return code + members + evidence + e2e + sections + rules, own

    def chapter_rules(self):
        out = []
        for num, v in self.P.coverage.items():
            if 'ALL' not in v['who'] or num == '4.X' or not self.S.range(num):
                continue
            if num.split('.')[0] in PROJECT_CHAPTERS or num in PROJECT_RULES + READ_FIRST_ONLY or any(under(num, r) for r in ITEM_ROOTS):
                continue
            if re.match(r'^\d+\.0 Decisions taken', self.S.title(num)):
                continue
            out.append(num)
        return sorted(out, key=natkey)

    def read_first_sections(self):
        out = []
        for num, v in self.P.coverage.items():
            if 'ALL' in v['who'] and num not in ('3.4', '3.6'):
                out.append(num)
        return sorted(set(out) | set(EXTRA_READ_FIRST), key=natkey)

    def e2e_ids_of(self, wp, cls):
        for c, n, mode, ids in wp.e2e:
            if c == cls and ids:
                return ids
        allids = self.P.e2e_ids.get(cls, [])
        taken = [x for other in self.P.wps.values() if other.id != wp.id
                 for c, n, mode, ids in other.e2e if c == cls and ids and mode in ('write', 'both') for x in ids]
        writes = [(c, n, m, i) for c, n, m, i in wp.e2e if c == cls and m in ('write', 'both')]
        if writes and taken:
            return [x for x in allids if x not in taken]
        return allids

    # ---- acceptance rows that name the deliverables
    def acceptance(self, wp, own):
        S = self.S
        names = {t.rsplit('.', 1)[1] for t in wp.types if len(t.rsplit('.', 1)[1]) >= 6} - COMMON_NAMES
        ids = {e2e_tag(x) for c, n, m, i in wp.e2e for x in self.e2e_ids_of(wp, c)}
        classes = set(wp.l3) | {c for c, n, m, i in wp.e2e}
        paths = {S.ep[m[3:]]['path'] for m in wp.members if m.startswith('EP:') and m[3:] in S.ep}
        covered = [S.range(n) for n in own]
        rows = []
        for i, aid, row in S.ac_rows:
            if any(s <= i < e for s, e in covered):
                continue
            if (any(re.search('`' + re.escape(n) + r'[`.(]', row) for n in names) or any(re.search(r'\b' + re.escape(x) + r'\b', row) for x in ids)
                    or any(('`' + c) in row for c in classes) or any(p in row for p in paths)):
                rows.append(i)
        return rows

    # ---- one work-package issue
    def work_package(self, wp):
        S, P = self.S, self.P
        pieces, own = self.excerpts(wp)
        out = [NOTE.format(sv=S.version, pv=P.version), '']
        days = f', about {wp.effort / P.ep_per_day:.1f} working days' if P.ep_per_day else ''
        out += ['| Owner | Sprint | Deadline | Effort | Kind |', '|---|---|---|---|---|',
                f'| {self.person(wp.owner)} | {self.sprint_text(wp.sprint)} | **{wp.deadline}** | '
                f'{wp.effort} EP{days} | {wp.kind} |', '']
        out.append(f'Rules for every work package: {self.ref(READ_FIRST, "the READ FIRST issue")} · all work packages: {self.ref(INDEX, "the index issue")}')
        out += ['', ENGLISH_CVS]
        out += ['', '## Goal', '', sanitize(wp.delivers or wp.title + '.')]
        def wp_line(d):              # GitHub shows the title of a referenced issue next to its number
            n, w = self.numbers.get(d), P.wps.get(d)
            who = f' ({w.owner}, S{w.sprint})' if w else ''
            return f'- #{n}{who}' if n else f'- `{d}`' + (f' {sanitize(w.title)}' if w else '') + who
        out += ['', '## Depends on (merged in earlier sprints, or your own work)', '']
        out += [wp_line(d) for d in wp.uses] or ['- nothing: this work package can start at once']
        if wp.used_by:
            out += ['', '## Later work that builds on this', ''] + [wp_line(u) for u in wp.used_by]
        out += ['', '## Deliverables', '']
        if wp.types:
            out += [f'### Types ({len(wp.types)})', '', '| Type | Package | Kind | Pattern role(s) | Responsibility | Spec |', '|---|---|---|---|---|---|']
            for t in sorted(wp.types, key=lambda x: (x.rsplit('.', 1)[0], x.rsplit('.', 1)[1])):
                pkg, n = t.rsplit('.', 1)
                r = S.inv_row(t)
                out.append(sanitize(f'| `{n}` | `{pkg}` | {r["kind"]} | {r["role"]} | {r["resp"]} | {r["spec"]} |') if r
                           else f'| `{n}` | `{pkg}` | see the code excerpt | - | see the code excerpt | - |')
            out.append('')
        if wp.members:
            out += ['### Members you add to shared files (GR-5)', '']
            for m in wp.members:
                if re.match(r'^F\d+$', m):
                    sig = re.findall(r'`([^`]+)`', S.L[S.f_rows[m]])[0]
                    out.append(f'- [ ] `ScreeningService` {m}: `{sig}` (13.5)')
                elif m.startswith('EP:'):
                    e = S.ep[m[3:]]
                    out.append(f'- [ ] endpoint `{e["method"]} {e["path"]}`, operationId `{m[3:]}`, in `{e["ctl"]}.{e["cm"]}` ({e["sub"]})')
                elif m == 'SS:skeleton':
                    out.append('- [ ] `ScreeningService` skeleton: `Collaborators`, fields, constructor and the shared private helpers (13.5.2)')
                elif m.startswith('ASM:'):
                    part = m[4:]
                    what = {'skeleton': 'constants, records `Ports` and `Overrides`, fields, constructor head, `start()`, `close()` and accessors',
                            'helpers': 'helpers `stageModels`, `selection`, `promptVersions`, `priceTable`'}.get(part, f'block {part}')
                    out.append(f'- [ ] `EcspAssembly` {what} (3.5.2)')
                elif m.startswith('CFG:'):
                    out.append(f'- [ ] `EcspConfiguration`, part `{m[4:]}` (3.5.4)')
                else:
                    out.append(f'- [ ] {m}')
            out.append('')
        if wp.files:
            out += ['### Files', ''] + [f'- [ ] {sanitize(f)}' for f in wp.files] + ['']
        ev = []
        for c in wp.l3:
            cells = [x.strip() for x in S.L[S.l3_rows[c]].strip()[1:-1].split(' | ')] if c in S.l3_rows else [f'`{c}`', '?']
            ev.append(f'- [ ] L3 class {cells[0]}, demonstrates {cells[1]} (cases in the 18.7 excerpt)')
        for nc in wp.nc:
            cells = [x.strip() for x in S.L[S.nc_rows[nc]].strip()[1:-1].split(' | ')]
            ev.append(f'- [ ] negative compile case {nc}: {cells[1]}; required diagnostic {cells[2]}; demonstrates {cells[3]} (2.7.4)')
        for a in sorted(wp.arch, key=natkey):
            cells = [x.strip() for x in S.L[S.a_rows[a]].strip()[1:-1].split(' | ')]
            ev.append(f'- [ ] ArchUnit {a} {cells[1]}: {cells[2]}; demonstrates {cells[4]} (3.6)')
        if ev:
            out += ['### Pattern evidence (GR-6)', ''] + [sanitize(x) for x in ev] + ['']
        if wp.e2e:
            out += ['### End-to-end scenarios', '']
            n = self.numbers.get(wp.id)
            for c, cnt, mode, ids in wp.e2e:
                verb = {'write': 'write', 'green': 'make green', 'both': 'write and make green'}[mode]
                note = ''
                if mode == 'write' and wp.sprint < 4:
                    note = f'; merge the class with `@Disabled("#{n if n else "<this issue>"}: pending S4 integration")` (GR-7)'
                elif mode in ('green', 'both'):
                    note = '; green in two consecutive C2 runs, no `@Disabled` left (GR-7)'
                out.append(f'- [ ] `{c}`: {verb} {cnt} scenario{"s" if cnt != 1 else ""}{note}')
                if mode in ('write', 'both'):
                    for x in self.e2e_ids_of(wp, c):
                        out.append(f'  - [ ] {e2e_tag(x)} {sanitize(S.e2e_method(x))}')
            out.append('')
        acs = self.acceptance(wp, own)
        if acs:
            out += ['## Acceptance criteria that name your deliverables', '',
                    'Rows of the acceptance tables of the specification that mention a type, scenario, class or endpoint of this work package '
                    '(the acceptance tables inside the excerpts apply as well):', '']
            groups = collections.OrderedDict()
            for i in acs:
                groups.setdefault(S.section_of(i), (S.table_header(i), []))[1].append(S.L[i])
            for num, (hdr, rows) in groups.items():
                out += [f'**{sanitize(S.title(num))}**', '', sanitize('\n'.join(hdr + rows)), '']
        slug = wp.id.lower()
        c2 = S.c2_command()
        out += ['## How to deliver', '',
                f'1. Branch from `main`: `wp/{slug}-<short-summary>` (GR-9).',
                f'2. Work and test only inside the dev container. Before the pull request, rebase on `main` and run C2 of 2.9.1 from `backend/`: `{c2}` (17.7.3).',
                f'3. Open the pull request titled `{wp.id}: <imperative, lower-case summary>` with `Closes #{self.numbers.get(wp.id, "<this issue>")}`, '
                'the C2 `BUILD SUCCESS` line with date and commit, and the lists of delivered types and of the members added to shared files (DoD-10).',
                '4. Check the Definition of Done yourself (no review is requested), write `DoD checked` in the description and squash merge (GR-8); the squash commit is the pull-request title.',
                f'5. Deadline: **{wp.deadline}** (GR-2).', '']
        out += ['## Definition of Done (responsibilities part 1.2)', '']
        for did, item, how in P.dod:
            if item.startswith('Retired') or (did == 'DoD-12' and wp.kind != 'front-end'):
                continue
            out.append(sanitize(f'- [ ] **{did}** {item} _Checked by: {how}_'))
        if P.dod_extra:
            out += ['', details('Extra Definition-of-Done items by kind of work package', 'responsibilities 1.2', sanitize('\n'.join(P.dod_extra)))]
        out += ['', '## Security rules (responsibilities part 1.1, binding)', '', sanitize('\n'.join(l for l in P.subsection(1, '### 1.1') if l.strip())), '',
                details('Ground rules GR-1 .. GR-12 and merge rules MI-1 .. MI-5 (responsibilities part 1)', 'responsibilities 1',
                        sanitize('\n'.join(l for l in P.lines(1)[1:] if l.startswith('- **GR-')) + '\n\n'
                                 + '\n'.join(l for l in P.subsection(1, '### 1.3') if l.strip())))]
        head = '\n'.join(out)
        labels = ['work-package', f'sprint-{wp.sprint}', KIND_LABEL.get(wp.kind, 'kind:code')]
        if not wp.deadline.endswith('23:59'):
            labels.append('planned-sequencing')
        login = P.members.get(wp.owner, {}).get('login')
        return Rendered(wp.id, f'{wp.id}: {wp.title}', labels, [login] if login else [], wp.sprint,
                        self.assemble(wp.id, head, pieces, 'Specification excerpts (verbatim)'))

    # ---- the pinned rules issue and the index
    def read_first(self):
        S, P = self.S, self.P
        pieces = []
        for num in self.read_first_sections():
            r = S.range(num) if num != '4.X' else S.range_by_title(P.coverage['4.X']['title'].split(' (')[0])
            if r:
                pieces.append((f'Spec {S.title(num) if num != "4.X" else S.L[r[0]].lstrip("# ")}', f'spec {num}', sanitize(S.text(r))))
        out = [NOTE.format(sv=S.version, pv=P.version), '',
               '## How the work is organized', '',
               f'- The plan has {len(P.wps)} work packages. Each has one issue, assigned to its owner, with the labels `work-package`, `sprint-N` and `kind:*` '
               f'and the milestone of its sprint. {self.ref(INDEX, "The index issue")} lists them by sprint.',
               '- Your issue holds everything you need: the goal, the deliverables, the dependencies, the normative code and the specification '
               'sections of the work package (verbatim, in collapsed blocks), the Definition of Done and the rules. Long excerpts continue in the '
               'comments right below the description.',
               '- The issues are generated from `docs/bil482-spec.md` and `docs/responsibilities.md` and kept in step with them by the skill '
               '`bil482-update-spec` (GR-12). Discuss in comments. If an issue and the documents disagree, the documents prevail.',
               '- This issue holds the rules that bind every work package: part 1 and part 2 of `docs/responsibilities.md` below, and the binding '
               'sections of the specification in the excerpts.', '',
               '## Ground rules (responsibilities part 1)', '', sanitize(P.part_text(1)), '',
               '## Calendar (responsibilities part 2)', '', sanitize(P.part_text(2))]
        return Rendered(READ_FIRST, 'READ FIRST: rules, workflow and calendar for every work package', [PLANNING_LABEL], [], None,
                        self.assemble(READ_FIRST, '\n'.join(out), pieces, 'Specification sections that bind every work package (verbatim)'))

    def index(self):
        S, P = self.S, self.P
        out = [NOTE.format(sv=S.version, pv=P.version), '',
               f'Rules for every work package: {self.ref(READ_FIRST, "the READ FIRST issue")}. One issue per work package; the description of each '
               'issue is complete for its owner (GR-12).', '', ENGLISH_CVS, '']
        for s in sorted({w.sprint for w in P.wps.values()}):
            out += [f'## {self.sprint_text(s)}', '', '| Issue | Work package | Owner | Deadline | Effort (EP) |', '|---|---|---|---|---|']
            for w in [w for w in P.wps.values() if w.sprint == s]:
                out.append(f'| {self.ref(w.id, "-")} | `{w.id}` {sanitize(w.title)} | {w.owner} | {w.deadline} | {w.effort} |')
            out.append('')
        out += ['## Members', '', '| Member | GitHub | Work packages | Effort (EP) |', '|---|---|---|---|']
        for short, m in P.members.items():
            ws = [w for w in P.wps.values() if w.owner == short]
            out.append(f'| {m["full"]} | @{m["login"]} | {len(ws)} | {sum(w.effort for w in ws)} |')
        return Rendered(INDEX, 'Work plan: index of all work packages by sprint', [PLANNING_LABEL], [], None,
                        self.assemble(INDEX, '\n'.join(out), [], ''))

    # ---- description + comments
    def assemble(self, key, head, pieces, excerpt_title):
        blocks = []
        for summary, src, md in pieces:
            whole = details(summary, src, md)
            if len(whole) <= PART_MAX - 1500:
                blocks.append((summary, whole))
                continue
            chunks = split_md(md, PART_MAX - 3000)
            for k, ch in enumerate(chunks):
                s2 = f'{summary} (part {k + 1} of {len(chunks)})'
                blocks.append((s2, details(s2, src, ch)))
        if not blocks:
            assert len(head) <= PART_MAX, key
            return [head]
        intro = (f'## {excerpt_title}\n\nOpen a block to read it. Blocks that do not fit into this description continue in the comments right '
                 'below, in this order:\n\n')
        reserve = len(intro) + sum(len(s) + 60 for s, _ in blocks) + 200
        body_blocks, comments, where, cur = [], [], [], None
        size = len(head) + reserve
        for s, blk in blocks:
            if cur is None and size + len(blk) + 2 <= PART_MAX:
                body_blocks.append(blk)
                size += len(blk) + 2
                where.append(0)
                continue
            if cur is None:
                cur = []
            if cur and sum(len(x) + 2 for x in cur) + len(blk) + 400 > PART_MAX:
                comments.append(cur)
                cur = []
            cur.append(blk)
            where.append(len(comments) + 1)
        if cur:
            comments.append(cur)
        toc = '\n'.join(f'{k + 1}. {sanitize(s)}' + (' (this description)' if w == 0 else f' (comment {w} below)')
                        for k, ((s, _), w) in enumerate(zip(blocks, where)))
        body = head + '\n\n' + intro + toc + ('\n\n' + '\n\n'.join(body_blocks) if body_blocks else '')
        parts = [body]
        n = len(comments)
        for k, c in enumerate(comments):
            parts.append(f'**{excerpt_title} of `{key}`, comment {k + 1} of {n}** (continued from the description)\n\n' + '\n\n'.join(c))
        for p in parts:
            assert len(p) <= PART_MAX, (key, len(p))
        return parts

    def render(self, key):
        if key == READ_FIRST:
            return self.read_first()
        if key == INDEX:
            return self.index()
        return self.work_package(self.P.wps[key])

    def keys(self):
        return [READ_FIRST, INDEX] + list(self.P.wps)


# ================================================================ GitHub
@dataclasses.dataclass
class LiveIssue:
    key: str
    number: int
    node_id: str
    title: str
    state: str
    labels: list
    assignees: list
    milestone: int | None
    body: str
    comments: dict                 # part number (2..) -> {'id', 'body'}


class GitHub:
    def __init__(self, root, dry=False):
        self.root, self.dry = root, dry
        self.repo = run(['gh', 'repo', 'view', '--json', 'nameWithOwner', '-q', '.nameWithOwner'], cwd=root).stdout.strip()

    def api(self, method, path, payload=None, paginate=False, pause=0.0):
        args = ['gh', 'api', '-X', method, path, '-H', 'Accept: application/vnd.github+json']
        if paginate:
            args += ['--paginate', '--jq', '.[] | tojson']
        stdin = None
        if payload is not None:
            args += ['--input', '-']
            stdin = json.dumps(payload)
        for attempt in range(6):
            p = subprocess.run(args, input=stdin, capture_output=True, text=True, encoding='utf-8', cwd=self.root)
            if p.returncode == 0:
                if pause:
                    time.sleep(pause)
                if paginate:
                    return [json.loads(x) for x in p.stdout.splitlines() if x.strip()]
                return json.loads(p.stdout) if p.stdout.strip() else None
            err = (p.stderr + p.stdout).strip()
            # a refused request (rate limit) is always safe to repeat; a POST that may have reached GitHub is not:
            # rerunning the command is, because existing parts are found again by their markers
            if attempt < 5 and (RATE_LIMITED.search(err) or (method != 'POST' and TRANSIENT.search(err))):
                wait = 60 * (attempt + 1) if RATE_LIMITED.search(err) else 5 * (attempt + 1)
                print(f'  GitHub: {err.splitlines()[0][:120]}; retrying in {wait} s', file=sys.stderr)
                time.sleep(wait)
                continue
            sys.exit(f'error: gh api {method} {path}: {err}\n(the command can be run again: parts already written are recognized by their markers)')

    def mutate(self, method, path, payload=None, pause=1.0):
        if self.dry:
            print(f'  (dry run) {method} {path}')
            return {'number': 0, 'node_id': '', 'id': 0}
        return self.api(method, path, payload, pause=pause)

    def fetch(self, plan):
        issues = [i for i in self.api('GET', f'repos/{self.repo}/issues?state=all&per_page=100', paginate=True) if 'pull_request' not in i]
        comments = self.api('GET', f'repos/{self.repo}/issues/comments?per_page=100', paginate=True)
        live = {}
        for i in issues:
            m, _ = unmark(i.get('body') or '')
            key = m.group('key') if m else None
            if not key:
                t = re.match(r'^([A-Z]{2}\d-[A-Z0-9-]+): ', i['title'])
                if t and t.group(1) in plan.wps:
                    key = t.group(1)
                elif i['title'].startswith('READ FIRST:'):
                    key = READ_FIRST
                elif i['title'].startswith('Work plan: index'):
                    key = INDEX
            if not key or (key in live and live[key].number < i['number']):
                continue
            live[key] = LiveIssue(key, i['number'], i['node_id'], i['title'], i['state'], [l['name'] for l in i['labels']],
                                  [a['login'] for a in i['assignees']], (i.get('milestone') or {}).get('number'), i.get('body') or '', {})
        by_number = {v.number: v for v in live.values()}
        for c in comments:
            n = int(c['issue_url'].rsplit('/', 1)[1])
            m, _ = unmark(c.get('body') or '')
            if n in by_number and m and m.group('key') == by_number[n].key and int(m.group('part')) >= 2:
                by_number[n].comments.setdefault(int(m.group('part')), {'id': c['id'], 'body': c['body']})
        return live

    def milestones(self):
        out = {}
        for m in self.api('GET', f'repos/{self.repo}/milestones?state=all&per_page=100', paginate=True):
            s = re.match(r'^S(\d) ', m['title'])
            if s:
                out[int(s.group(1))] = m['number']
        return out

    def ensure_labels(self):
        have = {l['name'] for l in self.api('GET', f'repos/{self.repo}/labels?per_page=100', paginate=True)}
        for name, (color, desc) in LABELS.items():
            if name not in have:
                self.mutate('POST', f'repos/{self.repo}/labels', {'name': name, 'color': color, 'description': desc})

    def ensure_milestones(self, plan):
        have = self.milestones()
        for s, sp in plan.sprints.items():
            if s not in have:
                self.mutate('POST', f'repos/{self.repo}/milestones', {'title': f'S{s} {sp["name"]} ({sp["dates"]})'})
        return self.milestones()

    def pin(self, node_id):
        if self.dry:
            return
        run(['gh', 'api', 'graphql', '-f', 'query=mutation($id:ID!){pinIssue(input:{issueId:$id}){issue{number}}}', '-f', f'id={node_id}'],
            cwd=self.root, check=False)


# ================================================================ comparing generated and live issues
def live_parts(li):
    parts = [li.body] + [li.comments[k]['body'] for k in sorted(li.comments)]
    return parts


def part_state(text):
    m, content = unmark(text)
    edited = (m is None) or content_hash(content) != m.group('hash')
    return m, content, edited


def compare(r, li, milestones):
    """What differs between the generated issue r and the live issue li."""
    out = dict(meta=[], changed=[], edited=[], extra=[])
    if li.title != r.title:
        out['meta'].append('title')
    managed = sorted(l for l in li.labels if MANAGED_LABEL.match(l))
    if managed != sorted(r.labels):
        out['meta'].append('labels')
    if any(a.lower() not in {x.lower() for x in li.assignees} for a in r.assignees):
        out['meta'].append('assignee')
    want_ms = milestones.get(r.sprint) if r.sprint is not None else None
    if want_ms != li.milestone:
        out['meta'].append('milestone')
    lp = live_parts(li)
    for k, text in enumerate(lp):
        m, content, edited = part_state(text)
        if edited:
            out['edited'].append(k + 1)
        if k >= len(r.parts):
            out['extra'].append(k + 1)
        elif normalize(content) != normalize(r.parts[k]):
            out['changed'].append(k + 1)
    for k in range(len(lp), len(r.parts)):
        out['changed'].append(k + 1)
    gaps = sorted(set(range(2, max(li.comments) + 1)) - set(li.comments)) if li.comments else []
    if gaps:
        out['edited'] += gaps
    return out


def part_name(k):
    return 'description' if k == 1 else f'comment {k - 1}'


# ================================================================ commands
def resolve_keys(args_keys, keys, live):
    if not args_keys:
        return keys
    out = []
    for a in args_keys:
        a = a.strip().upper()
        if re.match(r'^#?\d+$', a):
            n = int(a.lstrip('#'))
            k = next((k for k, v in live.items() if v.number == n), None)
            if not k:
                sys.exit(f'error: issue #{n} is not a generated issue')
            out.append(k)
        elif a in keys:
            out.append(a)
        else:
            sys.exit(f'error: unknown key {a}; use a work-package id, READ-FIRST, INDEX or an issue number')
    return out


def context(args, need_live=True):
    root = repo_root()
    src = load_sources(root, args.ref)
    spec, plan = Spec(src.spec), Plan(src.resp)
    gh = GitHub(root, getattr(args, 'dry_run', False)) if need_live else None
    live = gh.fetch(plan) if need_live else {}
    return root, src, spec, plan, gh, live


def cmd_render(args):
    root = repo_root()
    src = load_sources(root, args.ref)
    spec, plan = Spec(src.spec), Plan(src.resp)
    numbers = json.load(open(args.numbers)) if args.numbers else {}
    if not args.numbers and not args.offline:
        numbers = {k: v.number for k, v in GitHub(root).fetch(plan).items()}
    rd = Renderer(spec, plan, numbers)
    keys = [k.upper() for k in args.keys] or rd.keys()
    out = args.out or tempfile.mkdtemp(prefix='ecsp-issues-')
    total = 0
    for key in keys:
        r = rd.render(key)
        d = os.path.join(out, key)
        os.makedirs(d, exist_ok=True)
        for k, p in enumerate(r.parts):
            with open(os.path.join(d, f'part-{k + 1:02d}.md'), 'w', encoding='utf-8') as f:
                f.write(p)
        with open(os.path.join(d, 'meta.json'), 'w', encoding='utf-8') as f:
            json.dump(dict(title=r.title, labels=r.labels, assignees=r.assignees, sprint=r.sprint, parts=len(r.parts),
                           hashes=[content_hash(p) for p in r.parts]), f, indent=1)
        total += sum(len(p) for p in r.parts)
        if not args.quiet:
            print(f'{key:14} parts={len(r.parts)} chars={sum(len(p) for p in r.parts)}')
    print(f'{len(keys)} issues, {total} characters, written to {out}')


def cmd_status(args):
    root, src, spec, plan, gh, live = context(args)
    rd = Renderer(spec, plan, {k: v.number for k, v in live.items()})
    ms = gh.milestones()
    counts = collections.Counter()
    print(f'documents: {src.ref[:12] if src.ref != "WORKTREE" else "working tree"}  (spec {spec.version}, responsibilities {plan.version})')
    for key in rd.keys():
        r = rd.render(key)
        li = live.get(key)
        if not li:
            print(f'{key:14} {"-":>5}  MISSING        no issue yet (apply --create)')
            counts['missing'] += 1
            continue
        c = compare(r, li, ms)
        if c['edited']:
            state, detail = 'EDITED', 'edited on GitHub: ' + ', '.join(part_name(k) for k in c['edited']) + f' (run: diff {key})'
        elif c['changed'] or c['meta'] or c['extra']:
            state = 'needs update'
            detail = ', '.join([part_name(k) for k in c['changed']] + c['meta'] + [f'{part_name(k)} no longer needed' for k in c['extra']])
        else:
            state, detail = 'in sync', ''
        counts[state] += 1
        print(f'{key:14} #{li.number:<4}  {state:14} {detail}')
    known = set(rd.keys())
    for key, li in sorted(live.items(), key=lambda kv: kv[1].number):
        if key not in known:
            print(f'{key:14} #{li.number:<4}  ORPHAN         the work package is no longer in {RESP_PATH}; close or relabel it by hand')
            counts['orphan'] += 1
    print('summary: ' + ', '.join(f'{v} {k}' for k, v in sorted(counts.items())))
    if counts['EDITED']:
        print('next: run "diff KEY" for each EDITED issue and carry the edits into the documents (workflow B of SKILL.md).')
    elif counts['needs update'] or counts['missing']:
        print('next: "apply" writes the generated content to the issues' + (' ("apply --create" adds the missing ones).' if counts['missing'] else '.'))


def baseline(root, marker, key, numbers, current_src, current_render):
    """The content generated when this part was last written: the script and the documents at the marker's commit."""
    ref = marker.group('ref')
    part = int(marker.group('part'))
    if ref == current_src.ref:
        r = current_render
        return (r.parts[part - 1] if part <= len(r.parts) else None), 'current documents'
    if ref == 'WORKTREE':
        return None, 'unknown (written from a working tree)'
    with tempfile.TemporaryDirectory() as tmp:
        old = os.path.join(tmp, 'ecsp_issues.py')
        p = run(['git', 'show', f'{ref}:{SCRIPT_PATH}'], cwd=root, check=False)
        if p.returncode != 0:
            run(['git', 'fetch', '--quiet', 'origin'], cwd=root)
            p = run(['git', 'show', f'{ref}:{SCRIPT_PATH}'], cwd=root, check=False)
        if p.returncode != 0:
            return None, f'unknown (commit {ref[:12]} not found)'
        with open(old, 'w', encoding='utf-8') as f:
            f.write(p.stdout)
        with open(os.path.join(tmp, 'numbers.json'), 'w') as f:
            json.dump(numbers, f)
        out = os.path.join(tmp, 'out')
        q = run([sys.executable, old, 'render', key, '--ref', ref, '--numbers', os.path.join(tmp, 'numbers.json'), '--out', out, '--quiet'],
                cwd=root, check=False)
        path = os.path.join(out, key, f'part-{part:02d}.md')
        if q.returncode != 0 or not os.path.exists(path):
            return None, f'unknown (could not regenerate commit {ref[:12]})'
        with open(path, encoding='utf-8') as f:
            return f.read(), f'generated at commit {ref[:12]}'


def locate(spec_lines, lines):
    """Specification line numbers (1-based) of a run of quoted lines."""
    want = [l.replace(ZW, '').rstrip() for l in lines]
    while want and not want[0].strip():
        want.pop(0)
    while want and not want[-1].strip():
        want.pop()
    if not want:
        return []
    hits = []
    for i, l in enumerate(spec_lines):
        if l.rstrip() == want[0] and all(i + k < len(spec_lines) and spec_lines[i + k].rstrip() == w for k, w in enumerate(want)):
            hits.append(i + 1)
    if hits:
        return [(h, h + len(want) - 1) for h in hits[:5]]
    single = []
    for w in want:
        if len(w.strip()) > 12:
            single += [(i + 1, i + 1) for i, l in enumerate(spec_lines) if l.rstrip() == w][:2]
    return single[:6]


def src_of(lines, upto):
    for i in range(min(upto, len(lines) - 1), -1, -1):
        m = re.match(r'^<!-- src: (.*) -->$', lines[i])
        if m:
            return m.group(1)
    return 'issue text outside the excerpts (header, deliverables, rules: docs/responsibilities.md or generated wording)'


def cmd_diff(args):
    root, src, spec, plan, gh, live = context(args)
    keys = resolve_keys([args.key], [READ_FIRST, INDEX] + list(plan.wps), live)
    key = keys[0]
    li = live.get(key)
    if not li:
        sys.exit(f'{key} has no issue yet')
    numbers = {k: v.number for k, v in live.items()}
    rd = Renderer(spec, plan, numbers)
    r = rd.render(key)
    print(f'#{li.number} {li.title}')
    any_edit = False
    for k, text in enumerate(live_parts(li)):
        m, content, edited = part_state(text)
        if not edited:
            continue
        any_edit = True
        print(f'\n=== {part_name(k + 1)}: edited on GitHub ===')
        base, how = (None, 'unknown (marker removed)') if m is None else baseline(root, m, key, numbers, src, r)
        if base is None:
            print(f'baseline: {how}; comparing with the current documents instead')
            base = r.parts[k] if k < len(r.parts) else ''
        else:
            exact = content_hash(base) == m.group('hash')
            print(f'baseline: {how}' + ('' if exact else ' (approximate: it does not match the stored hash)'))
        a, b = normalize(base).split('\n'), normalize(content).split('\n')
        for tag, i1, i2, j1, j2 in difflib.SequenceMatcher(a=a, b=b, autojunk=False).get_opcodes():
            if tag == 'equal':
                continue
            print(f'\n--- generated lines {i1 + 1}-{i2}   +++ GitHub lines {j1 + 1}-{j2}   [{src_of(a, i1)}]')
            for line in a[i1:i2]:
                print('- ' + line)
            for line in b[j1:j2]:
                print('+ ' + line)
            old = a[i1:i2] if i2 > i1 else a[max(0, i1 - 2):i1 + 2]
            hits = locate(spec.L, old)
            if hits:
                print('    in ' + SPEC_PATH + ': lines ' + ', '.join(f'{s}-{e}' if s != e else f'{s}' for s, e in hits))
            else:
                print('    not quoted verbatim from the specification (generated wording or responsibilities.md)')
    if not any_edit:
        print('no edits made on GitHub')
    pending = []
    lp = live_parts(li)
    for k in range(max(len(lp), len(r.parts))):
        old = normalize(unmark(lp[k])[1]) if k < len(lp) else ''
        new = normalize(r.parts[k]) if k < len(r.parts) else ''
        if old != new:
            pending.append((k, old, new))
    if pending:
        print('\n=== pending: what apply would write (live -> generated) ===')
        for k, old, new in pending:
            d = list(difflib.unified_diff(old.split('\n'), new.split('\n'), f'{part_name(k + 1)} (live)', f'{part_name(k + 1)} (generated)', n=1, lineterm=''))
            print('\n'.join(d[:args.max_lines]))
            if len(d) > args.max_lines:
                print(f'... {len(d) - args.max_lines} more lines')
    else:
        print('\nnothing pending: the issue matches the documents' + (' apart from the edits above' if any_edit else ''))


def script_matches_ref(root, ref):
    if ref == 'WORKTREE':
        return True
    p = run(['git', 'show', f'{ref}:{SCRIPT_PATH}'], cwd=root, check=False)
    with open(os.path.abspath(__file__), encoding='utf-8') as f:
        return p.returncode == 0 and p.stdout == f.read()


def cmd_apply(args):
    root, src, spec, plan, gh, live = context(args)
    if src.ref == 'WORKTREE' and not args.allow_worktree:
        sys.exit('error: apply writes what is on main; use --ref origin/main (default) or add --allow-worktree on purpose')
    if not script_matches_ref(root, args.ref):
        sys.exit(f'error: this copy of the script differs from {args.ref}; pull first so that the issues are generated by the reviewed script')
    problems = check_all(spec, plan)
    if problems['error']:
        print('\n'.join('error: ' + e for e in problems['error']))
        sys.exit('error: fix the documents first (see "check")')
    rd = Renderer(spec, plan, {k: v.number for k, v in live.items()})
    keys = resolve_keys(args.keys, rd.keys(), live)
    accept = set(rd.keys()) if args.accept_edits else set()
    if args.create:
        gh.ensure_labels()
        ms = gh.ensure_milestones(plan)
    else:
        ms = gh.milestones()
    created = []
    for key in keys:
        if key in live:
            continue
        if not args.create:
            print(f'{key}: no issue yet (use --create)')
            continue
        r = rd.render(key)
        payload = dict(title=r.title, body=mark(key, 1, len(r.parts), src.ref, r.parts[0]), labels=r.labels, assignees=r.assignees)
        if r.sprint is not None and r.sprint in ms:
            payload['milestone'] = ms[r.sprint]
        res = gh.mutate('POST', f'repos/{gh.repo}/issues', payload, pause=2.0)
        print(f'{key}: created #{res["number"]}')
        created.append(key)
        rd.numbers[key] = res['number']
        live[key] = LiveIssue(key, res['number'], res.get('node_id', ''), r.title, 'open', list(r.labels), list(r.assignees),
                              payload.get('milestone'), payload['body'], {})
    if created and not args.dry_run:
        time.sleep(3)
        fresh = gh.fetch(plan)              # the issue list can lag behind a creation by a few seconds
        for k, v in live.items():
            fresh.setdefault(k, v)
        live = fresh
        rd = Renderer(spec, plan, {k: v.number for k, v in live.items()})
    updated, refused = 0, []
    for key in keys:
        li = live.get(key)
        if not li:
            continue
        r = rd.render(key)
        c = compare(r, li, ms)
        if c['edited'] and key not in accept:
            refused.append(f'#{li.number} {key}')
            continue
        if not (c['changed'] or c['meta'] or c['extra'] or (c['edited'] and key in accept)):
            continue
        n = len(r.parts)
        lp = live_parts(li)
        patch = {}
        if 'title' in c['meta']:
            patch['title'] = r.title
        if 'labels' in c['meta']:
            patch['labels'] = sorted(set(l for l in li.labels if not MANAGED_LABEL.match(l)) | set(r.labels))
        if 'assignee' in c['meta']:
            patch['assignees'] = sorted(set(li.assignees) | set(r.assignees))
        if 'milestone' in c['meta']:
            patch['milestone'] = ms.get(r.sprint) if r.sprint is not None else None
        _, old_body, _ = part_state(lp[0])
        if 1 in c['changed'] or 1 in c['edited'] or len(lp) != n:
            patch['body'] = mark(key, 1, n, src.ref, keep_checks(r.parts[0], old_body))
        if patch:
            gh.mutate('PATCH', f'repos/{gh.repo}/issues/{li.number}', patch)
        for k in range(2, n + 1):
            part = mark(key, k, n, src.ref, r.parts[k - 1])
            if k in li.comments:
                if k in c['changed'] or k in c['edited'] or len(lp) != n:
                    gh.mutate('PATCH', f'repos/{gh.repo}/issues/comments/{li.comments[k]["id"]}', {'body': part})
            else:
                gh.mutate('POST', f'repos/{gh.repo}/issues/{li.number}/comments', {'body': part}, pause=2.0)
        for k, cm in li.comments.items():
            if k > n:
                gh.mutate('DELETE', f'repos/{gh.repo}/issues/comments/{cm["id"]}')
        updated += 1
        print(f'{key}: #{li.number} updated (' + ', '.join([part_name(x) for x in c['changed']] + c['meta']) + ')')
    for key in created:
        if key in (READ_FIRST, INDEX) and key in live:
            gh.pin(live[key].node_id)
            print(f'{key}: #{live[key].number} pinned')
    print(f'{len(created)} created, {updated} updated' + (f'; refused (edited on GitHub, run diff and carry the edits into the documents, '
                                                          f'then apply with --accept-edits): {", ".join(refused)}' if refused else ''))


# ================================================================ consistency checks
def check_all(spec, plan):
    S, P = spec, plan
    err, warn = [], []
    owners = collections.defaultdict(list)
    for w in P.wps.values():
        if w.owner not in P.members:
            err.append(f'{w.id}: member {w.owner} has no row in the member table of part 3')
        for t in w.types:
            owners[t].append(w.id)
            if t not in S.type_code and not S.inv_row(t):
                err.append(f'{w.id}: type {t} has neither code nor a 3.4 row in the specification')
        for m in w.members:
            if re.match(r'^F\d+$', m) and m not in S.f_rows:
                err.append(f'{w.id}: {m} is not a row of 13.5.1')
            if m.startswith('EP:') and m[3:] not in S.ep:
                err.append(f'{w.id}: operationId {m[3:]} is not a row of 15.5.0')
        for c in w.l3:
            if c not in S.l3_rows:
                err.append(f'{w.id}: L3 class {c} is not in 18.7')
        for nc in w.nc:
            if nc not in S.nc_rows:
                err.append(f'{w.id}: {nc} is not a row of 2.7.4')
        for a in w.arch:
            if a not in S.a_rows:
                err.append(f'{w.id}: ArchUnit {a} is not a row of 3.6.1')
        for d in w.uses + w.used_by:
            if d not in P.wps:
                err.append(f'{w.id}: unknown work package {d}')
        for c, n, mode, ids in w.e2e:
            if c not in P.e2e_ids and c not in CLASS_SECTIONS and c not in S.inv18:
                err.append(f'{w.id}: E2E class {c} is not in part 7.5')
    for t, ws in owners.items():
        if len(ws) > 1:
            err.append(f'type {t} is built by several work packages: {", ".join(ws)}')
    names = {t.rsplit('.', 1)[1] for t in owners}
    rows = collections.defaultdict(list)
    for (p, n), row in S.inv.items():
        rows[row['line']].append((p, n))
    for line, types in sorted(rows.items()):
        if not any(n in names for p, n in types):            # nested types share the row of their enclosing type
            warn.append(f'type {types[0][0]}.{types[0][1]} (3.4) is in no work package: assign it in part 5 of {RESP_PATH}')
    for t in sorted(S.type_code):
        if t not in owners:
            warn.append(f'type {t} has code in the specification but is in no work package: assign it in part 5 of {RESP_PATH}')
    for f in S.f_rows:
        if sum(1 for w in P.wps.values() if f in w.members) != 1:
            warn.append(f'facade method {f} is not in exactly one work package')
    for o in S.ep:
        if sum(1 for w in P.wps.values() if f'EP:{o}' in w.members) != 1:
            warn.append(f'endpoint {o} is not in exactly one work package')
    for c, ids in P.e2e_ids.items():
        for n in ids:
            if n not in S.e2e_sub and n not in S.e2e_row:
                err.append(f'{e2e_tag(n)} of {c} (part 7.5) is not a scenario of 18.4 or 18.5')
    listed = {n for ids in P.e2e_ids.values() for n in ids}
    for n in sorted(set(S.e2e_sub) | set(S.e2e_row)):
        line = S.L[S.e2e_row[n]] if n in S.e2e_row else S.text(S.e2e_sub[n])
        if n not in listed and 'retired' not in line.lower():
            warn.append(f'{e2e_tag(n)} of the specification is in no class of part 7.5')
    for num in P.coverage:
        if num != '4.X' and not S.range(num):
            err.append(f'part 9 lists section {num}, which the specification does not have')
    for (i, lev, num, t) in S.heads:
        if num and num.count('.') == 1 and not any(under(k, num) or under(num, k) for k in P.coverage):
            warn.append(f'section {num} of the specification is not in the coverage map (part 9)')
    if S.c2_command() is None:
        err.append('no C2 row in 2.9.1')
    for esc in sorted(set(re.findall(r'\\u00[89][0-9A-Fa-f]', '\n'.join(S.L)))):
        warn.append(f'the specification contains the escape {esc}: GitHub rewrites it in issue text (the issue then shows a wrong '
                    f'character and stays EDITED); write it as \\x{esc[-2:]} instead, as 9.5 does')
    return dict(error=err, warning=warn)


def cmd_check(args):
    root = repo_root()
    src = load_sources(root, args.ref)
    spec, plan = Spec(src.spec), Plan(src.resp)
    res = check_all(spec, plan)
    rd = Renderer(spec, plan, {})
    for key in rd.keys():
        try:
            rd.render(key)
        except (AssertionError, KeyError, StopIteration) as e:
            res['error'].append(f'{key}: cannot be generated ({type(e).__name__}: {e})')
    mirror = os.path.join(root, MIRROR_PATH)
    if os.path.exists(mirror):
        with open(mirror, encoding='utf-8') as a, open(os.path.join(root, SCRIPT_PATH), encoding='utf-8') as b:
            if a.read() != b.read():
                res['warning'].append(f'{MIRROR_PATH} differs from {SCRIPT_PATH}; both skill copies must be identical')
    for e in res['error']:
        print('error: ' + e)
    for w in res['warning']:
        print('warning: ' + w)
    print(f'{len(plan.wps)} work packages, spec {spec.version}, responsibilities {plan.version}: '
          f'{len(res["error"])} errors, {len(res["warning"])} warnings')
    sys.exit(1 if res['error'] else 0)


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest='cmd', required=True)
    p = sub.add_parser('status')
    p.add_argument('--ref', default='origin/main')
    p.set_defaults(func=cmd_status)
    p = sub.add_parser('diff')
    p.add_argument('key')
    p.add_argument('--ref', default='origin/main')
    p.add_argument('--max-lines', type=int, default=400)
    p.set_defaults(func=cmd_diff)
    p = sub.add_parser('apply')
    p.add_argument('keys', nargs='*')
    p.add_argument('--ref', default='origin/main')
    p.add_argument('--accept-edits', action='store_true', help='overwrite issues edited on GitHub (after their edits are in the documents)')
    p.add_argument('--create', action='store_true', help='create the issues that do not exist yet')
    p.add_argument('--dry-run', action='store_true')
    p.add_argument('--allow-worktree', action='store_true')
    p.set_defaults(func=cmd_apply)
    p = sub.add_parser('render')
    p.add_argument('keys', nargs='*')
    p.add_argument('--ref', default='origin/main')
    p.add_argument('--out')
    p.add_argument('--numbers', help='JSON file {key: issue number}; default: read from GitHub')
    p.add_argument('--offline', action='store_true', help='do not ask GitHub for issue numbers')
    p.add_argument('--quiet', action='store_true')
    p.set_defaults(func=cmd_render)
    p = sub.add_parser('check')
    p.add_argument('--ref', default='origin/main')
    p.set_defaults(func=cmd_check)
    args = ap.parse_args()
    sys.stdout.reconfigure(line_buffering=True)
    args.func(args)


if __name__ == '__main__':
    main()
