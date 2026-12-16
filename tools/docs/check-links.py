#!/usr/bin/env python3
"""Internal markdown link checker for DP-3510/core (doc-05, decision D25).

Verifies every relative link target in the given markdown files:

- inline links            [text](path/to/page.md)   and images ![alt](...)
- reference-style links   [text][ref] resolved via  [ref]: path/to/page.md
- fragment anchors        page.md#heading checked against GitHub-style heading
                          slugs of the target file (same-file #frag too)

External URLs (http/https/mailto/...), and links inside fenced code blocks or
inline code spans are not checked. A directory target passes when the directory
exists; an extension-less target also tries <target>.md, <target>/index.md and
<target>/README.md (GitHub rendering rules).

Known violations: links whose unresolved repo-relative target is exactly one of
the planned top-level doc directories below are reported as KNOWN-VIOLATION and
do not fail the check. The set is currently empty — every planned top-level
directory has landed (doc-08d reconciliation); the mechanism is retained for
future planned directories.

Usage: check-links.py <repo-relative-md-file>...
Exit code 1 when any broken internal link is found.
"""

import os
import re
import sys
import unicodedata

REPO_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))

# Planned top-level doc directories that do not exist yet (doc-02/D24 tree).
# docs/README.md links them deliberately; doc-05 must exclude them until the
# migration lands. Keys are repo-relative, no trailing slash.
# docs/guides and docs/operations landed with doc-08a and every remaining
# planned directory landed by doc-08c — the set is EMPTY since doc-08d
# reconciliation; keep it only as the mechanism for future planned dirs.
PLANNED_TARGETS = {
}

INLINE_LINK_RE = re.compile(r"!?\[[^\]]*\]\(\s*<?([^)>\s]+)>?(?:\s+[\"'][^\"']*[\"'])?\s*\)")
REF_DEF_RE = re.compile(r"^ {0,3}\[([^\]]+)\]:\s*<?([^>\s]+)>")
REF_USE_RE = re.compile(r"!?\[[^\]]*\]\[([^\]]+)\]")
SHORTCUT_REF_RE = re.compile(r"(?<!!)\[([^\]]+)\](?!\()")
FENCE_RE = re.compile(r"^ {0,3}(```|~~~)")
INLINE_CODE_RE = re.compile(r"`[^`]*`")
HEADING_RE = re.compile(r"^ {0,3}(#{1,6})\s+(.*?)\s*#*\s*$")
SETEXT_RE = re.compile(r"^ {0,3}(=+|-+)\s*$")

EXTERNAL_SCHEMES = ("http://", "https://", "mailto:", "tel:", "ftp://", "data:")


def is_external(dest):
    return dest.lower().startswith(EXTERNAL_SCHEMES)


def strip_fragment(dest):
    """Return (path_part, fragment) for a link destination."""
    if "#" in dest:
        path, frag = dest.split("#", 1)
        return path, frag
    return dest, ""


def github_slug(heading):
    """GitHub-style heading anchor: lowercase, drop punctuation, spaces -> '-'.

    GitHub keeps ASCII hyphen and underscore; other punctuation/symbols are
    removed and each space becomes one hyphen.
    """
    text = heading.strip().lower()
    out = []
    for ch in text:
        if ch in "-_":
            out.append(ch)
        elif ch == " ":
            out.append("-")
        elif unicodedata.category(ch)[0] in ("P", "S", "C", "Z"):
            continue
        else:
            out.append(ch)
    return "".join(out)


def heading_slugs(lines):
    """Set of GitHub slugs for all headings (ATX + setext) in a markdown file."""
    slugs = set()
    counts = {}
    prev_kind = None
    prev_text = ""

    def add(text):
        slug = github_slug(text)
        n = counts.get(slug, 0)
        counts[slug] = n + 1
        slugs.add(slug if n == 0 else f"{slug}-{n}")

    for raw in lines:
        line = raw.rstrip("\n")
        m = HEADING_RE.match(line)
        if m:
            add(m.group(2))
            prev_kind = "heading"
            prev_text = ""
            continue
        if SETEXT_RE.match(line) and prev_kind == "text":
            add(prev_text)
            prev_kind = "heading"
            prev_text = ""
            continue
        if line.strip():
            prev_kind = "text"
            prev_text = line.strip()
        else:
            prev_kind = None
            prev_text = ""
    return slugs


def strip_html_comments(line, in_comment):
    """Remove HTML comment segments from one line; returns (text, still_open)."""
    out = []
    i = 0
    while i < len(line):
        if in_comment:
            end = line.find("-->", i)
            if end == -1:
                return "".join(out), True
            in_comment = False
            i = end + 3
            continue
        start = line.find("<!--", i)
        if start == -1:
            out.append(line[i:])
            break
        out.append(line[i:start])
        end = line.find("-->", start + 4)
        if end == -1:
            return "".join(out), True
        i = end + 3
    return "".join(out), in_comment


def iter_links(lines):
    """Yield (lineno, dest) for link-like constructs outside code/comments."""
    in_fence = False
    fence_char = None
    in_comment = False
    ref_defs = {}
    for idx, raw in enumerate(lines):
        line, in_comment = strip_html_comments(raw.rstrip("\n"), in_comment)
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
        m = REF_DEF_RE.match(line)
        if m:
            ref_defs[m.group(1).strip().lower()] = m.group(2)
            continue
        # strip inline code spans so `[a](b)` inside backticks is ignored
        scan = INLINE_CODE_RE.sub("``", line)
        seen_here = set()
        for m in INLINE_LINK_RE.finditer(scan):
            seen_here.add(m.group(1))
            yield idx + 1, m.group(1)
        for m in REF_USE_RE.finditer(scan):
            ref = m.group(1).strip().lower()
            if ref in ref_defs and ref_defs[ref] not in seen_here:
                seen_here.add(ref_defs[ref])
                yield idx + 1, ref_defs[ref]
        for m in SHORTCUT_REF_RE.finditer(scan):
            ref = m.group(1).strip().lower()
            if ref in ref_defs and ref_defs[ref] not in seen_here:
                seen_here.add(ref_defs[ref])
                yield idx + 1, ref_defs[ref]


def resolve_target(src_file, dest_path):
    """Resolve a link path part to an existing filesystem path, or None."""
    if dest_path.startswith("/"):
        base = os.path.join(REPO_ROOT, dest_path.lstrip("/"))
    else:
        base = os.path.normpath(os.path.join(os.path.dirname(src_file), dest_path))
    candidates = [base]
    if not os.path.splitext(base)[1]:
        candidates += [
            base + ".md",
            os.path.join(base, "index.md"),
            os.path.join(base, "README.md"),
        ]
    for cand in candidates:
        if os.path.exists(cand):
            return cand
    return None


def repo_relative(path):
    return os.path.relpath(path, REPO_ROOT).replace(os.sep, "/")


def main(argv):
    files = [os.path.join(REPO_ROOT, f) for f in argv[1:]]
    broken = []
    known = []
    anchor_cache = {}

    def slugs_for(path):
        if path not in anchor_cache:
            try:
                with open(path, "r", encoding="utf-8") as fh:
                    anchor_cache[path] = heading_slugs(fh.read().splitlines())
            except OSError:
                anchor_cache[path] = set()
        return anchor_cache[path]

    for src in files:
        try:
            with open(src, "r", encoding="utf-8") as fh:
                lines = fh.read().splitlines()
        except OSError as e:
            print(f"SKIP {repo_relative(src)}: {e}", file=sys.stderr)
            continue
        rel_src = repo_relative(src)
        for lineno, dest in iter_links(lines):
            dest = dest.strip().strip("<>")
            if not dest or is_external(dest):
                continue
            path_part, frag = strip_fragment(dest)
            if path_part == "":
                target = src
            else:
                target = resolve_target(src, path_part)
                if target is None:
                    # known-violation: planned top-level doc directory (doc-02)
                    if path_part.startswith("/"):
                        cand_rel = path_part.lstrip("/")
                    else:
                        cand_rel = repo_relative(
                            os.path.normpath(os.path.join(os.path.dirname(src), path_part))
                        )
                    if cand_rel.rstrip("/") in PLANNED_TARGETS:
                        known.append((rel_src, lineno, dest))
                    else:
                        broken.append((rel_src, lineno, dest, "target not found"))
                    continue
            if frag and target.lower().endswith(".md"):
                if frag.lower() not in slugs_for(target):
                    broken.append(
                        (
                            rel_src,
                            lineno,
                            dest,
                            f"anchor #{frag} not found in {repo_relative(target)}",
                        )
                    )

    seen = set()
    uniq_broken = []
    for item in broken:
        if item not in seen:
            seen.add(item)
            uniq_broken.append(item)

    for rel, lineno, dest in known:
        print(f"  KNOWN-VIOLATION {rel}:{lineno}: {dest} (planned doc dir)")
    if uniq_broken:
        print(f"check-links: {len(uniq_broken)} broken internal link(s):")
        for rel, lineno, dest, why in uniq_broken:
            print(f"  {rel}:{lineno}: {dest}  ({why})")
        return 1
    print(f"check-links: OK ({len(files)} files scanned, {len(known)} known violation(s) excluded)")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
