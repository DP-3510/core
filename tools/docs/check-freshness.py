#!/usr/bin/env python3
"""Freshness lint for evergreen docs pages (doc-07b, external-audit doc-07 EPIC).

Extends the blocking doc-check suite (check-docs.sh stage 4) with the freshness
rules that docs/development/versioning.md + docs/DOCUMENTATION_STANDARDS.md
already define:

Scope: every committable markdown file under docs/ (tracked + untracked, same
list check-docs.sh passes in). Files outside docs/ are ignored — the
`Last verified` convention binds docs pages only.

Rules:

1. Footer presence + parse. Every in-scope page must END with a footer line
   `**Last verified:** <version> — <YYYY-MM-DD>` as its last non-empty line
   (outside fenced code). The version string must be non-empty and the date a
   valid ISO calendar date. Missing or unparseable footer = FAIL (the
   standards say "every page"; a warn-only mode would let drift accumulate
   silently — documented choice per doc-07-decomposition.md §3.2).
2. Staleness thresholds (evergreen pages only): marker age > WARN_DAYS prints
   a WARNING (non-failing); age > FAIL_DAYS is a FAIL. Policy: warn-at-180d /
   fail-at-365d, the decomposition's suggested defaults adopted as the
   implementer-discretion choice (doc-07-decomposition.md §6.2). A footer date
   in the future is a WARNING (clock skew is plausible; a wrong claim is not
   worth blocking on, but it should be visible).
3. Guarantees-registry Status enum. Scoped narrowly to
   docs/testing/guarantees-registry.md: inside markdown tables whose header row
   has exactly 4 cells with last cell `Status`, every data row's last cell must
   be one of REGISTRY_STATUSES (covered / partial / documented-limitation).
   Other tables in the file (the Status-legend table, footnotes) are ignored —
   this is a table-cell check, not a generic markdown parser.

Exemptions (enumerated, never silent — doc-07-decomposition.md §3.2):

- docs/<version>/... frozen release snapshots (any docs/ path whose first
  segment after docs/ starts with a digit, e.g. docs/2.0.0/). Frozen trees are
  point-in-time archives: footer PRESENCE and staleness are exempt (they
  predate the convention), but per doc-07-decomposition.md §3.2 a frozen page
  that DOES carry a `**Last verified:**` footer as its last non-empty line
  must still parse (non-empty version + valid ISO date) — a malformed marker
  is a defect even in an archive.
- docs/templates/ — template files carry the literal `<version> —
  <YYYY-MM-DD>` placeholder, not a real marker.

There is no silent whitelist. The documented baseline
FOOTER_PENDING_PREFIXES below was emptied at doc-08d migration
reconciliation — every doc-08 copy target now carries compliant footers, so a
missing footer fails unconditionally on evergreen pages. The mechanism is kept
only for future in-flight migration dirs: a missing footer under a baseline
prefix would be reported as KNOWN-VIOLATION (non-failing) while present
footers stay fully enforced — the same known-violations pattern as
check-links.py PLANNED_TARGETS. Any new baseline entry must be enumerated in
the script header AND mirrored on docs/development/maintenance.md.

Usage: check-freshness.py <repo-relative-md-file>...
Exit code 1 when any FAIL-level violation is found (warnings do not fail).
"""

import datetime
import os
import re
import sys

REPO_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))

DOCS_PREFIX = "docs/"

# Frozen snapshot trees: docs/<version>/... where <version> starts with a digit
# (docs/2.0.0/, future docs/2.1.0/, ...). Exempt from all freshness rules.
FROZEN_DIR_RE = re.compile(r"^docs/\d[^/]*/")

# Template pages carry placeholder markers, not real verification dates.
EXEMPT_PREFIXES = (
    "docs/templates/",
)

# Documented baseline (doc-07b): directory prefixes whose pages are mid-
# migration and do not yet carry `Last verified` footers. Missing footer
# under these prefixes = KNOWN-VIOLATION (non-failing, printed); present
# footers are fully enforced. EMPTIED at doc-08d reconciliation — every
# doc-08a/b/c copy target was verified footer-complete before emptying;
# mirrored on docs/development/maintenance.md. Do not extend silently.
FOOTER_PENDING_PREFIXES = (
)

# The only file the registry Status enum check applies to.
REGISTRY_FILE = "docs/testing/guarantees-registry.md"
REGISTRY_STATUSES = {"covered", "partial", "documented-limitation"}

WARN_DAYS = 180
FAIL_DAYS = 365

FOOTER_RE = re.compile(
    r"^\s*\*\*Last verified:\*\*\s*(?P<version>\S.*?)\s+[—–-]\s+"
    r"(?P<date>\d{4}-\d{2}-\d{2})\b"
)
FENCE_RE = re.compile(r"^ {0,3}(```|~~~)")
TABLE_ROW_RE = re.compile(r"^\s*\|")
SEP_CELL_RE = re.compile(r"^:?-{3,}:?$")


def repo_relative(path):
    return os.path.relpath(path, REPO_ROOT).replace(os.sep, "/")


def is_frozen(rel):
    return bool(FROZEN_DIR_RE.match(rel))


def is_template(rel):
    for prefix in EXEMPT_PREFIXES:
        if rel.startswith(prefix):
            return True
    return False


def check_frozen_footer(lines, rel, violations):
    """Frozen pages: no footer required, but a carried footer must parse."""
    last_idx = None
    for idx in range(len(lines) - 1, -1, -1):
        if lines[idx].strip():
            last_idx = idx
            break
    if last_idx is None:
        return
    line = lines[last_idx]
    if "Last verified" not in line:
        return
    m = FOOTER_RE.match(line)
    if not m:
        violations.append(
            (rel, last_idx + 1, "frozen page carries a malformed "
             "'**Last verified:' footer")
        )
        return
    version = m.group("version").strip()
    try:
        datetime.date.fromisoformat(m.group("date"))
    except ValueError:
        violations.append(
            (rel, last_idx + 1, f"frozen page footer date invalid "
             f"[{m.group('date')}]")
        )
        return
    if not version or "<" in version or ">" in version:
        violations.append(
            (rel, last_idx + 1, f"frozen page footer version invalid [{version}]")
        )


def split_table_cells(line):
    """Split a markdown table row into stripped cell strings."""
    parts = line.strip().split("|")
    # leading/trailing empty strings from the outer pipes
    if parts and parts[0].strip() == "":
        parts = parts[1:]
    if parts and parts[-1].strip() == "":
        parts = parts[:-1]
    return [p.strip() for p in parts]


def is_separator_row(cells):
    return all(SEP_CELL_RE.match(c) for c in cells) and len(cells) > 0


def validate_status_block(block, rel, violations):
    """Check one contiguous markdown table block; `block` = [(lineno, line)]."""
    header = split_table_cells(block[0][1])
    # guarantee tables: exactly 4 columns, last header cell `Status`
    if len(header) != 4 or header[-1].lower() != "status":
        return
    for lineno, row in block[1:]:
        cells = split_table_cells(row)
        if len(cells) != 4 or is_separator_row(cells):
            continue
        status = cells[-1].strip().strip("`")
        if status not in REGISTRY_STATUSES:
            violations.append(
                (
                    rel,
                    lineno,
                    f"registry Status [{status}] not in "
                    f"{sorted(REGISTRY_STATUSES)}",
                )
            )


def check_registry_statuses(lines, rel, violations):
    """Validate Status cells in 4-column guarantee tables of the registry."""
    block = []
    for idx, line in enumerate(lines):
        if TABLE_ROW_RE.match(line):
            block.append((idx + 1, line))
            continue
        if block:
            validate_status_block(block, rel, violations)
            block = []
    if block:
        validate_status_block(block, rel, violations)


def footer_pending(rel):
    for prefix in FOOTER_PENDING_PREFIXES:
        if rel.startswith(prefix):
            return True
    return False


def check_footer(lines, rel, today, violations, warnings, known):
    """Enforce the `**Last verified:**` footer presence/parse/staleness."""
    in_fence = False
    fence_char = None
    footer_idx = None
    footer_match = None

    for idx, raw in enumerate(lines):
        line = raw.rstrip("\n")
        fence = FENCE_RE.match(line)
        if fence:
            ch = fence.group(1)[0]
            if not in_fence:
                in_fence = True
                fence_char = ch
            elif ch == fence_char:
                in_fence = False
                fence_char = None
            continue
        if in_fence:
            continue
        m = FOOTER_RE.match(line)
        if m:
            footer_idx = idx
            footer_match = m

    if footer_match is None:
        if footer_pending(rel):
            known.append(rel)
        else:
            violations.append(
                (rel, 0, "missing '**Last verified:' footer (last non-empty line)")
            )
        return

    # footer must be the last non-empty line
    trailing = lines[footer_idx + 1 :]
    if any(t.strip() for t in trailing):
        violations.append(
            (
                rel,
                footer_idx + 1,
                "'**Last verified:' footer is not the last non-empty line",
            )
        )
        return

    version = footer_match.group("version").strip()
    if not version or "<" in version or ">" in version:
        violations.append(
            (rel, footer_idx + 1, f"footer version string invalid [{version}]")
        )
        return

    date_str = footer_match.group("date")
    try:
        verified = datetime.date.fromisoformat(date_str)
    except ValueError:
        violations.append(
            (rel, footer_idx + 1, f"footer date not a valid ISO date [{date_str}]")
        )
        return

    age = (today - verified).days
    if age < 0:
        warnings.append(
            (
                rel,
                footer_idx + 1,
                f"footer date [{date_str}] is in the future",
            )
        )
    elif age > FAIL_DAYS:
        violations.append(
            (
                rel,
                footer_idx + 1,
                f"stale footer: verified {date_str} ({age}d ago > {FAIL_DAYS}d)",
            )
        )
    elif age > WARN_DAYS:
        warnings.append(
            (
                rel,
                footer_idx + 1,
                f"aging footer: verified {date_str} ({age}d ago > {WARN_DAYS}d)",
            )
        )


def main(argv):
    files = [os.path.join(REPO_ROOT, f) for f in argv[1:]]
    today = datetime.date.today()
    violations = []
    warnings = []
    known = []
    scanned = 0
    exemptions = 0

    for src in files:
        rel = repo_relative(src)
        if not rel.startswith(DOCS_PREFIX):
            continue
        if is_template(rel):
            exemptions += 1
            continue
        try:
            with open(src, "r", encoding="utf-8") as fh:
                lines = fh.read().splitlines()
        except OSError as e:
            print(f"SKIP {rel}: {e}", file=sys.stderr)
            continue
        if is_frozen(rel):
            exemptions += 1
            check_frozen_footer(lines, rel, violations)
            continue
        scanned += 1
        check_footer(lines, rel, today, violations, warnings, known)
        if rel == REGISTRY_FILE:
            check_registry_statuses(lines, rel, violations)

    for rel in known:
        print(f"  KNOWN-VIOLATION {rel}: missing '**Last verified:' footer "
              f"(doc-08 migration in flight — FOOTER_PENDING_PREFIXES)")
    for rel, lineno, msg in warnings:
        print(f"  WARN {rel}:{lineno}: {msg}")
    if violations:
        print(f"check-freshness: {len(violations)} violation(s):")
        for rel, lineno, msg in violations:
            loc = f"{rel}:{lineno}" if lineno else rel
            print(f"  {loc}: {msg}")
        return 1
    print(
        f"check-freshness: OK ({scanned} files scanned, "
        f"{exemptions} exemptions, {len(known)} known violation(s), "
        f"{len(warnings)} warning(s))"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
