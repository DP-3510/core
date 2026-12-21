#!/usr/bin/env python3
"""API-surface drift gate: docs/ <-> core/src/main/java (dg-01).

Keeps `docs/` signature declarations locked to the Java sources in both
directions, at per-member granularity (plan/docs-full-coverage section 01,
decisions D1-D4):

- Source index: every `public` type declaration under
  `core/src/main/java/**/*.java` (top-level + nested, FQN = package +
  enclosing types) with its `public` members (methods, constructors,
  fields). Member collection is depth-1 scoped: `public` lines inside
  NON-public nested types, anonymous classes and method bodies are NOT
  members of the manifest type. `public` AND `protected` members are
  first-class API surface (identical canon/slug/coverage/drift treatment);
  bare (modifier-less) field declarations inside interfaces are a FAIL
  tripwire.
- Doc extractor: ` ```java signature ` fenced blocks in the markdown
  files passed on argv. Two block kinds: type-declaration blocks (first
  line `public class|interface|enum|@interface ...`, legal anywhere
  under committable docs/) and member-signature blocks (legal ONLY
  under `docs/reference/api/`, owner resolved from the file path).
- Checks: manifest <-> index equality, pending-file hygiene, doc->source
  drift (always enforced, including pending types), source->doc coverage
  gated by the pending file, enum-constant presence in enum type pages,
  and orphan-page rules under `docs/reference/api/`.

Data files (created by dg-02, consumed here):

- tools/docs/api-coverage.txt — every public type FQN, one per line.
- tools/docs/api-coverage-pending.txt — rollout debt: `FQN/<slug>` member
  lines plus bare `FQN` lines for memberless types.

CLI:

    check-api-surface.py <repo-relative-md-file>...   # gate run (check-docs.sh stage 5)
    check-api-surface.py --list-types                 # emit all public type FQNs
    check-api-surface.py --emit-pending               # emit pending-file content
    check-api-surface.py --only <package-path> ...    # scope checks to one package subtree
    check-api-surface.py --self-test                  # embedded fixture harness

Output mirrors check-freshness.py: violations as `file:line: msg`, final
`check-api-surface: OK (...)` / `N violation(s)`, exit 1 on violations.
Pure stdlib Python 3; no markdown/java libraries.
"""

import os
import re
import sys

REPO_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))

JAVA_SRC_DIR = os.path.join(REPO_ROOT, "core", "src", "main", "java")
MANIFEST_FILE = "tools/docs/api-coverage.txt"
PENDING_FILE = "tools/docs/api-coverage-pending.txt"

DOCS_PREFIX = "docs/"
API_PREFIX = "docs/reference/api/"

# Frozen snapshot trees and template pages — same conventions as
# check-freshness.py (exemptions are enumerated, never silent).
FROZEN_DIR_RE = re.compile(r"^docs/\d[^/]*/")
EXEMPT_PREFIXES = (
    "docs/templates/",
)

SRC_PACKAGE_PREFIX = "io.github.dp3510.core."

MODIFIER_WORDS = frozenset({
    "public", "private", "protected", "static", "final", "abstract",
    "synchronized", "native", "strictfp", "transient", "volatile",
    "default", "sealed",
})
ACCESS_MODS = ("public", "protected", "private")
TYPE_KINDS = ("class", "interface", "enum", "record")

# First line of a type-declaration signature block (section 01 D3).
TYPE_DECL_LINE_RE = re.compile(
    r"^\s*public\s+(?:(?:abstract|final|static)\s+)*"
    r"(?:class|interface|enum|@interface)\s+\w+"
)

FENCE_OPEN_RE = re.compile(r"^ {0,3}(```|~~~)(.*)$")
FENCE_CLOSE_RE = re.compile(r"^ {0,3}(```|~~~)\s*$")


# ---------------------------------------------------------------------------
# Java tokenizer / parser
# ---------------------------------------------------------------------------

class Tok(object):
    __slots__ = ("kind", "text", "line")

    def __init__(self, kind, text, line):
        self.kind = kind      # 'ident' | 'punct' | 'str'
        self.text = text
        self.line = line


def tokenize(text):
    """Tokenize Java source; comments are dropped (positions kept via
    line numbers), string/char/text-block literals become single 'str'
    tokens so braces/semicolons inside them cannot confuse the scanner."""
    toks = []
    i = 0
    n = len(text)
    line = 1
    while i < n:
        c = text[i]
        if c == "\n":
            line += 1
            i += 1
            continue
        if c.isspace():
            i += 1
            continue
        if text.startswith("//", i):
            j = text.find("\n", i)
            i = n if j < 0 else j
            continue
        if text.startswith("/*", i):
            j = text.find("*/", i + 2)
            if j < 0:
                j = n - 2
            seg = text[i:j + 2]
            line += seg.count("\n")
            i = j + 2
            continue
        if text.startswith('"""', i):
            j = text.find('"""', i + 3)
            j = n if j < 0 else j + 3
            seg = text[i:j]
            line += seg.count("\n")
            toks.append(Tok("str", seg, line))
            i = j
            continue
        if c == '"' or c == "'":
            quote = c
            j = i + 1
            while j < n:
                if text[j] == "\\":
                    j += 2
                    continue
                if text[j] == quote:
                    j += 1
                    break
                if text[j] == "\n":
                    break
                j += 1
            seg = text[i:j]
            line += seg.count("\n")
            toks.append(Tok("str", seg, line))
            i = j
            continue
        if c.isalpha() or c in "_$":
            j = i + 1
            while j < n and (text[j].isalnum() or text[j] in "_$"):
                j += 1
            toks.append(Tok("ident", text[i:j], line))
            i = j
            continue
        toks.append(Tok("punct", c, line))
        i += 1
    return toks


def skip_annotation(toks, i):
    """i points at '@'; return pos after `@Name` + optional `(...)`."""
    n = len(toks)
    j = i + 1
    if j < n and toks[j].kind == "ident":
        j += 1
    if j < n and toks[j].text == "(":
        depth = 0
        while j < n:
            x = toks[j].text
            if x == "(":
                depth += 1
            elif x == ")":
                depth -= 1
                if depth == 0:
                    j += 1
                    break
            j += 1
    return j


def skip_braces(toks, i):
    """i points at '{'; return pos after the matching '}' (or EOF)."""
    n = len(toks)
    depth = 0
    while i < n:
        x = toks[i].text
        if x == "{":
            depth += 1
        elif x == "}":
            depth -= 1
            if depth == 0:
                return i + 1
        i += 1
    return n


def skip_parens(toks, i):
    """i points at '('; return pos after the matching ')'."""
    n = len(toks)
    depth = 0
    while i < n:
        x = toks[i].text
        if x == "(":
            depth += 1
        elif x == ")":
            depth -= 1
            if depth == 0:
                return i + 1
        i += 1
    return n


def lookahead_type_keyword(toks, i):
    """If a type declaration starts at i (after annotations/modifiers),
    return the index of its kind keyword; else None."""
    n = len(toks)
    k = i
    while k < n:
        t = toks[k]
        if t.text == "@":
            # `@interface Name` is an annotation-type declaration, not an
            # annotation use.
            if (k + 2 < n and toks[k + 1].text == "interface"
                    and toks[k + 2].kind == "ident"):
                return k
            k = skip_annotation(toks, k)
            continue
        if t.kind == "ident" and t.text in MODIFIER_WORDS:
            k += 1
            continue
        break
    if k < n and toks[k].kind == "ident" and toks[k].text in TYPE_KINDS:
        return k
    return None


class JavaType(object):
    __slots__ = (
        "name", "kind", "qualified", "fqn", "package", "package_path",
        "enclosing", "is_public", "members", "nested", "enum_constants",
        "line", "file", "doc_name", "slug_set", "member_canons",
    )

    def __init__(self, name, kind, qualified, fqn, package, enclosing,
                 is_public, line, file):
        self.name = name
        self.kind = kind
        self.qualified = qualified          # dotted, within package
        self.fqn = fqn
        self.package = package
        self.package_path = ""
        self.enclosing = enclosing          # list of enclosing type names
        self.is_public = is_public
        self.members = []                   # Member, declaration order
        self.nested = []                    # JavaType
        self.enum_constants = []            # (name, line)
        self.line = line
        self.file = file
        self.doc_name = qualified.replace(".", "-")
        self.slug_set = set()
        self.member_canons = set()


class Member(object):
    __slots__ = (
        "kind", "name", "canon", "modifiers", "access", "line", "file",
        "owner_fqn", "slug",
    )

    def __init__(self, kind, name, canon, modifiers, line, file):
        self.kind = kind          # 'method' | 'ctor' | 'field'
        self.name = name          # method/field name; '<init>' for ctors
        self.canon = canon        # whitespace-free signature, terminator cut
        self.modifiers = modifiers
        self.access = ""          # 'public' | 'protected' | '' (not extracted)
        self.line = line
        self.file = file
        self.owner_fqn = ""
        self.slug = ""


def parse_enum_constants(toks, pos, jtype, rel, violations):
    """Consume the enum-constant section of an enum body; returns pos of
    the first member (or the closing '}')."""
    n = len(toks)
    while pos < n:
        while pos < n and toks[pos].text == "@":
            pos = skip_annotation(toks, pos)
        if pos >= n:
            break
        t = toks[pos]
        if t.text == ";":
            return pos + 1
        if t.text == "}":
            return pos
        if t.kind != "ident":
            violations.append((rel, t.line,
                               "expected enum constant name"))
            return pos + 1
        jtype.enum_constants.append((t.text, t.line))
        pos += 1
        if pos < n and toks[pos].text == "(":
            pos = skip_parens(toks, pos)
        if pos < n and toks[pos].text == "{":
            pos = skip_braces(toks, pos)
        if pos >= n:
            break
        t = toks[pos]
        if t.text == ",":
            pos += 1
            continue
        if t.text == ";":
            return pos + 1
        if t.text == "}":
            return pos
        violations.append((rel, t.line,
                           "malformed enum constant list"))
        return pos + 1
    return pos


def parse_member(toks, pos, owner, rel, violations):
    """Parse one member declaration (or initializer block) at pos.
    Returns (Member|None, new_pos)."""
    n = len(toks)

    # classification: first top-level '('/'='/';'/'{' decides the kind
    j = pos
    pd = 0
    mkind = None
    first_paren = -1
    while j < n:
        x = toks[j].text
        if x == "@":
            j = skip_annotation(toks, j)
            continue
        if x == "(":
            if pd == 0:
                mkind = "method"
                first_paren = j
                break
            pd += 1
        elif x == ")":
            pd -= 1
        elif pd == 0:
            if x == "=" or x == ";":
                mkind = "field"
                break
            if x == "{" or x == "}":
                mkind = "block"
                break
        j += 1
    if mkind is None:
        violations.append((rel, toks[pos].line if pos < n else 0,
                           "unbalanced member declaration"))
        return None, n
    if mkind == "block":
        if toks[j].text == "{":
            return None, skip_braces(toks, j)
        return None, j

    sig_end = -1
    term_pos = -1
    if mkind == "method":
        pd = 0
        k = pos
        while k < n:
            x = toks[k].text
            if x == "@":
                k = skip_annotation(toks, k)
                continue
            if x == "(":
                pd += 1
            elif x == ")":
                pd -= 1
            elif pd == 0 and (x == "{" or x == ";"):
                term_pos = k
                break
            k += 1
        if term_pos < 0:
            violations.append((rel, toks[pos].line,
                               "unbalanced method declaration"))
            return None, n
        sig_end = term_pos
        if toks[term_pos].text == "{":
            new_pos = skip_braces(toks, term_pos)
        else:
            new_pos = term_pos + 1
    else:  # field
        pd = 0
        bd = 0
        delim = -1
        k = pos
        while k < n:
            x = toks[k].text
            if x == "@":
                k = skip_annotation(toks, k)
                continue
            if x == "(":
                pd += 1
            elif x == ")":
                pd -= 1
            elif x == "{":
                bd += 1
            elif x == "}":
                if bd == 0 and pd == 0:
                    break
                bd -= 1
            elif pd == 0 and bd == 0:
                if x == ";":
                    term_pos = k
                    break
                if x in ("=", ",") and delim < 0:
                    delim = k
            k += 1
        if term_pos < 0 or k >= n:
            violations.append((rel, toks[pos].line,
                               "unbalanced field declaration"))
            return None, n
        sig_end = term_pos
        new_pos = term_pos + 1
        # declared name = last ident before the first top-level
        # '=' / ',' / ';' of the declaration
        name_end = delim if delim >= 0 else term_pos
        name = None
        for q in range(name_end - 1, pos - 1, -1):
            if toks[q].kind == "ident":
                name = toks[q].text
                break
        # modifiers + canon start: skip leading annotation groups
        cs = pos
        while cs < n and toks[cs].text == "@":
            cs = skip_annotation(toks, cs)
        canon = "".join(t.text for t in toks[cs:sig_end])
        member = Member("field", name or "", canon,
                        collect_modifiers(toks, cs), toks[cs].line
                        if cs < n else toks[pos].line, rel)
        finish_member(member, owner, rel, violations)
        return member, new_pos

    # method / ctor
    name = None
    for q in range(first_paren - 1, pos - 1, -1):
        if toks[q].kind == "ident":
            name = toks[q].text
            break
    if name is None:
        violations.append((rel, toks[pos].line,
                           "cannot extract member name"))
        return None, new_pos
    cs = pos
    while cs < n and toks[cs].text == "@":
        cs = skip_annotation(toks, cs)
    canon = "".join(t.text for t in toks[cs:sig_end])
    kind = "ctor" if name == owner.name else "method"
    member_name = "<init>" if kind == "ctor" else name
    member = Member(kind, member_name, canon,
                    collect_modifiers(toks, cs), toks[cs].line
                    if cs < n else toks[pos].line, rel)
    finish_member(member, owner, rel, violations)
    return member, new_pos


def collect_modifiers(toks, i):
    """Modifier set of a declaration starting at i (annotations skipped)."""
    n = len(toks)
    mods = set()
    while i < n:
        t = toks[i]
        if t.text == "@":
            i = skip_annotation(toks, i)
            continue
        if t.kind == "ident" and t.text in MODIFIER_WORDS:
            mods.add(t.text)
            i += 1
            continue
        break
    return frozenset(mods)


def finish_member(member, owner, rel, violations):
    """Record a parsed member on its owner + run source tripwires.

    `public` and `protected` members are first-class API surface (section
    01, adjudicated 2026-12-17): both are collected with identical
    canon/slug/coverage/drift treatment. `private`/package-private members
    are never extracted."""
    if "public" in member.modifiers:
        member.access = "public"
    elif "protected" in member.modifiers:
        member.access = "protected"
    if member.access:
        member.owner_fqn = owner.fqn
        owner.members.append(member)
    if rel.endswith(".java"):
        if (owner.kind == "interface" and member.kind == "field"
                and not member.modifiers):
            violations.append((rel, member.line,
                               "bare field declaration inside interface ["
                               + owner.fqn + "]"))


def parse_member_sequence(toks, pos, owner, pkg, rel, violations):
    """Parse member declarations until the closing '}' (consumed) or EOF.
    Used for type bodies and for member-signature doc blocks."""
    n = len(toks)
    while pos < n:
        t = toks[pos]
        if t.text == "}":
            return pos + 1
        if t.text == ";":
            pos += 1
            continue
        if lookahead_type_keyword(toks, pos) is not None:
            nested, pos = parse_type_decl(
                toks, pos, owner.enclosing + [owner.name], pkg,
                owner.kind, rel, violations)
            if nested is not None:
                owner.nested.append(nested)
            continue
        _, new_pos = parse_member(toks, pos, owner, rel, violations)
        pos = new_pos if new_pos > pos else pos + 1
    return pos


def parse_type_decl(toks, pos, enclosing, pkg, parent_kind, rel, violations):
    """Parse one type declaration starting at pos. Returns (JavaType|None,
    new_pos)."""
    n = len(toks)
    if pos >= n:
        return None, pos
    mods = set()
    i = pos
    while i < n:
        t = toks[i]
        if t.text == "@":
            if (i + 2 < n and toks[i + 1].text == "interface"
                    and toks[i + 2].kind == "ident"):
                break
            i = skip_annotation(toks, i)
            continue
        if t.kind == "ident" and t.text in MODIFIER_WORDS:
            mods.add(t.text)
            i += 1
            continue
        break
    kind = None
    if i + 1 < n and toks[i].text == "@" and toks[i + 1].text == "interface":
        kind = "annotation"
        i += 2
    elif i < n and toks[i].kind == "ident" and toks[i].text in TYPE_KINDS:
        kind = toks[i].text
        i += 1
    if kind is None or i >= n or toks[i].kind != "ident":
        violations.append((rel, toks[pos].line,
                           "cannot parse type declaration"))
        return None, pos + 1
    name = toks[i].text
    i += 1
    access = [m for m in ACCESS_MODS if m in mods]
    is_public = ("public" in mods
                 or (parent_kind in ("interface", "annotation")
                     and not access))
    qualified = ".".join(list(enclosing) + [name])
    fqn = (pkg + "." if pkg else "") + qualified
    jtype = JavaType(name, kind, qualified, fqn, pkg, list(enclosing),
                     is_public, toks[pos].line, rel)
    # header: scan to the body '{' at paren depth 0
    pd = 0
    body_open = -1
    while i < n:
        x = toks[i].text
        if x == "(":
            pd += 1
        elif x == ")":
            pd -= 1
        elif x == "{" and pd == 0:
            body_open = i
            break
        elif x == ";" and pd == 0:
            break
        i += 1
    if body_open < 0:
        violations.append((rel, jtype.line,
                           "type declaration has no body"))
        return jtype, min(i + 1, n)
    i = parse_body(toks, body_open + 1, jtype, pkg, rel, violations)
    return jtype, i


def parse_body(toks, pos, jtype, pkg, rel, violations):
    if jtype.kind == "enum":
        pos = parse_enum_constants(toks, pos, jtype, rel, violations)
    return parse_member_sequence(toks, pos, jtype, pkg, rel, violations)


def parse_java_file(rel, text, violations):
    """Parse one .java file; returns list of top-level JavaType roots."""
    toks = tokenize(text)
    roots = []
    pos = 0
    n = len(toks)
    # package
    pkg = ""
    for idx, t in enumerate(toks):
        if t.kind == "ident" and t.text == "package":
            parts = []
            j = idx + 1
            while j < n and toks[j].text != ";":
                if toks[j].kind == "ident":
                    parts.append(toks[j].text)
                j += 1
            pkg = ".".join(parts)
            pos = j + 1 if j < n else n
            break
        if (t.kind == "ident" and t.text in TYPE_KINDS) or t.text == "@":
            break
    # imports
    while pos < n and toks[pos].kind == "ident" and toks[pos].text == "import":
        while pos < n and toks[pos].text != ";":
            pos += 1
        pos += 1
    while pos < n:
        if toks[pos].text == ";":
            pos += 1
            continue
        jt, pos = parse_type_decl(toks, pos, [], pkg, None, rel, violations)
        if jt is not None:
            roots.append(jt)
        if pos <= 0:
            pos += 1
    return roots


# ---------------------------------------------------------------------------
# Slugs (section 01 D2 — section 02 implements identically)
# ---------------------------------------------------------------------------

def slugify(name):
    """Acronym-aware kebab-case: boundary at lower/digit -> Upper and at
    Upper -> Upper+lower; '_' -> '-'; then lowercase."""
    out = []
    n = len(name)
    for i, ch in enumerate(name):
        if ch == "_":
            out.append("-")
            continue
        if ch.isupper() and i > 0:
            prev = name[i - 1]
            nxt = name[i + 1] if i + 1 < n else ""
            if (prev.islower() or prev.isdigit()
                    or (prev.isupper() and nxt.islower())):
                out.append("-")
        out.append(ch.lower())
    return "".join(out)


def assign_slugs(jtype, violations):
    """Derive member slugs + detect collisions (section 01 D2)."""
    counters = {}
    seen = {}
    for m in jtype.members:
        if m.kind == "field":
            base = m.name
            key = None
        elif m.kind == "ctor":
            base = "constructor"
            key = "<init>"
        else:
            base = slugify(m.name)
            key = ("method", m.name)
        if key is not None:
            counters[key] = counters.get(key, 0) + 1
            ordinal = counters[key]
        else:
            ordinal = 1
        m.slug = base if ordinal == 1 else "%s-%d" % (base, ordinal)
        if m.slug in seen:
            violations.append((m.file, m.line,
                               "slug collision [%s] in type [%s]"
                               % (m.slug, jtype.fqn)))
        else:
            seen[m.slug] = m
        jtype.slug_set.add(m.slug)
        jtype.member_canons.add(m.canon)


class SourceIndex(object):
    def __init__(self):
        self.types = {}          # fqn -> JavaType (public types only)
        self.by_simple = {}      # simple name -> [JavaType]
        self.members = 0


def build_index(java_items, violations):
    """java_items: list of (repo-rel-path, text). Returns SourceIndex."""
    index = SourceIndex()

    def visit(jtype):
        if jtype.is_public:
            assign_slugs(jtype, violations)
            if jtype.fqn in index.types:
                violations.append((jtype.file, jtype.line,
                                   "duplicate public type FQN [%s]"
                                   % jtype.fqn))
            else:
                index.types[jtype.fqn] = jtype
                index.by_simple.setdefault(jtype.name, []).append(jtype)
                index.members += len(jtype.members)
        for nt in jtype.nested:
            visit(nt)

    for rel, text in java_items:
        try:
            roots = parse_java_file(rel, text, violations)
        except Exception as e:  # parser must never kill the gate
            violations.append((rel, 0,
                               "internal parse error: %s" % e))
            continue
        for jt in roots:
            pkg_path = (jt.package[len(SRC_PACKAGE_PREFIX):]
                        if jt.package.startswith(SRC_PACKAGE_PREFIX)
                        else jt.package)
            for t in _all_types(jt):
                t.package_path = pkg_path
            visit(jt)
    return index


def _all_types(jtype):
    yield jtype
    for nt in jtype.nested:
        for t in _all_types(nt):
            yield t


def expected_doc_paths(jtype):
    """(type_page_path, member_dir_prefix) per section 01 D2."""
    base = API_PREFIX
    if jtype.package_path:
        base += jtype.package_path.replace(".", "/") + "/"
    type_page = base + jtype.doc_name + ".md"
    member_dir = base + jtype.doc_name + "/"
    return type_page, member_dir


# ---------------------------------------------------------------------------
# Doc extractor
# ---------------------------------------------------------------------------

class DocBlock(object):
    __slots__ = ("kind", "line", "decl_name", "decl_kind", "members",
                 "owner_fqn")

    def __init__(self, kind, line):
        self.kind = kind              # 'type' | 'member'
        self.line = line
        self.decl_name = ""
        self.decl_kind = ""
        self.members = []             # Member (public only)
        self.owner_fqn = ""


def parse_signature_block(rel, start_line, lines, violations):
    """Parse one ```java signature block into a DocBlock."""
    text = "\n".join(lines)
    toks = tokenize(text)
    first = ""
    for ln in lines:
        if ln.strip():
            first = ln
            break
    block = DocBlock("member", start_line)
    if TYPE_DECL_LINE_RE.match(first):
        block.kind = "type"
        jt, _ = parse_type_decl(toks, 0, [], "", None, rel,
                                violations)
        if jt is None:
            violations.append((rel, start_line,
                               "cannot parse signature type declaration"))
            return block
        block.decl_name = jt.name
        block.decl_kind = jt.kind
        block.members = flatten_members(jt)
    else:
        fake = JavaType("<doc>", "class", "<doc>", "<doc>", "", [],
                        True, start_line, rel)
        parse_member_sequence(toks, 0, fake, "", rel, violations)
        block.members = list(fake.members)
    return block


def flatten_members(jtype):
    out = list(jtype.members)
    for nt in jtype.nested:
        out.extend(flatten_members(nt))
    return out


def extract_docs(md_items, violations):
    """md_items: list of (repo-rel-path, text). Returns {rel: docfile}."""
    docfiles = {}
    for rel, text in md_items:
        if not rel.startswith(DOCS_PREFIX):
            continue
        if FROZEN_DIR_RE.match(rel):
            continue
        if any(rel.startswith(p) for p in EXEMPT_PREFIXES):
            continue
        blocks = []
        in_block = False
        fence_char = ""
        buf = []
        buf_start = 0
        for idx, raw in enumerate(text.splitlines()):
            line = raw.rstrip("\n")
            m = FENCE_OPEN_RE.match(line)
            if not in_block and m and m.group(2).strip() == "java signature":
                in_block = True
                fence_char = m.group(1)[0]
                buf = []
                buf_start = idx + 1
                continue
            if in_block:
                cm = FENCE_CLOSE_RE.match(line)
                if cm and cm.group(1)[0] == fence_char:
                    in_block = False
                    blocks.append(parse_signature_block(
                        rel, buf_start, buf, violations))
                    continue
                buf.append(line)
                continue
        if in_block:
            violations.append((rel, buf_start,
                               "unterminated ```java signature block"))
            blocks.append(parse_signature_block(
                rel, buf_start, buf, violations))
        docfiles[rel] = {"text": text, "blocks": blocks}
    return docfiles


# ---------------------------------------------------------------------------
# Manifest / pending files + gate checks
# ---------------------------------------------------------------------------

def parse_list_file(text):
    """`#`-comment list file -> [(lineno, entry)]."""
    entries = []
    if text is None:
        return entries
    for idx, raw in enumerate(text.splitlines(), 1):
        s = raw.split("#", 1)[0].strip()
        if s:
            entries.append((idx, s))
    return entries


def package_fqn_for(pkg_parts):
    if pkg_parts:
        return SRC_PACKAGE_PREFIX + ".".join(pkg_parts)
    return SRC_PACKAGE_PREFIX.rstrip(".")


def resolve_api_owner(index, rel):
    """Resolve a docs/reference/api/ path to an owner type FQN.
    Returns (fqn|None, err|None)."""
    if not rel.startswith(API_PREFIX):
        return None, "not under docs/reference/api/"
    rest = rel[len(API_PREFIX):]
    parts = rest.split("/")
    if len(parts) < 2 or not parts[-1].endswith(".md"):
        return None, "not a markdown page path"
    stem = parts[-1][:-3]
    dir_parts = parts[:-1]
    if stem == "README":
        return None, "package index page"
    # member-page shape: .../<pkg>/<Type>/<slug>.md -> owner is <Type>
    if dir_parts:
        tname = dir_parts[-1]
        pkg = package_fqn_for(dir_parts[:-1])
        fqn = pkg + "." + tname.replace("-", ".")
        if fqn in index.types:
            return fqn, None
    # type-page shape: .../<pkg>/<Type>.md -> owner is <Type>
    pkg = package_fqn_for(dir_parts)
    fqn = pkg + "." + stem.replace("-", ".")
    if fqn in index.types:
        return fqn, None
    return None, "owner type not found for path [%s]" % rel


def resolve_decl_owner(index, name):
    """Resolve a type-declaration simple name; returns (JavaType|None,
    err|None)."""
    cands = index.by_simple.get(name, [])
    if not cands:
        return None, "unknown type [%s]" % name
    if len(cands) > 1:
        return None, "ambiguous type name [%s]" % name
    return cands[0], None


def run_gate(java_items, md_items, manifest_text, pending_text, only,
             violations):
    """Full gate. Returns (index, docfiles, stats-dict)."""
    stats = {"types": 0, "members": 0, "files": 0, "pending": 0}

    index = build_index(java_items, violations)
    stats["types"] = len(index.types)
    stats["members"] = index.members
    docfiles = extract_docs(md_items, violations)
    stats["files"] = len(docfiles)

    scope_fqn = None
    scope_path = None
    if only:
        scope_fqn = SRC_PACKAGE_PREFIX + only.replace("/", ".") + "."
        scope_path = API_PREFIX + only.strip("/") + "/"

    def in_scope_fqn(fqn):
        return scope_fqn is None or fqn.startswith(scope_fqn)

    def in_scope_path(path):
        return scope_path is None or path.startswith(scope_path)

    # ---- manifest + pending -------------------------------------------
    manifest_set = set()
    pending_entries = []   # (lineno, fqn, slug|None)
    bare_pending = set()
    slug_pending = {}
    manifest_missing = manifest_text is None

    if manifest_missing:
        violations.append((MANIFEST_FILE, 0,
                           "manifest file missing [%s]" % MANIFEST_FILE))
    else:
        if pending_text is None:
            violations.append((PENDING_FILE, 0,
                               "pending file missing [%s]" % PENDING_FILE))
        for lineno, fqn in parse_list_file(manifest_text):
            manifest_set.add(fqn)
        for lineno, entry in parse_list_file(pending_text):
            if "/" in entry:
                fqn, slug = entry.rsplit("/", 1)
                pending_entries.append((lineno, fqn, slug))
            else:
                pending_entries.append((lineno, entry, None))
        stats["pending"] = len(pending_entries)

        # manifest <-> index equality (scoped)
        for fqn, t in index.types.items():
            if in_scope_fqn(fqn) and fqn not in manifest_set:
                violations.append((MANIFEST_FILE, 0,
                                   "public type missing from manifest [%s]"
                                   % fqn))
        for fqn in manifest_set:
            if in_scope_fqn(fqn) and fqn not in index.types:
                violations.append((MANIFEST_FILE, 0,
                                   "manifest FQN not present in source [%s]"
                                   % fqn))

        # pending hygiene (scoped)
        seen_pending = set()
        for lineno, fqn, slug in pending_entries:
            if not in_scope_fqn(fqn):
                continue
            key = (fqn, slug)
            if key in seen_pending:
                violations.append((PENDING_FILE, lineno,
                                   "duplicate pending line [%s]" % entry_str(fqn, slug)))
                continue
            seen_pending.add(key)
            if fqn not in manifest_set:
                violations.append((PENDING_FILE, lineno,
                                   "pending FQN not in manifest [%s]" % fqn))
                continue
            t = index.types.get(fqn)
            if slug is None:
                bare_pending.add(fqn)
            elif t is None or slug not in t.slug_set:
                violations.append((PENDING_FILE, lineno,
                                   "pending slug does not match a source member [%s]"
                                   % entry_str(fqn, slug)))
            else:
                slug_pending.setdefault(fqn, set()).add(slug)

    # ---- doc blocks: resolution + drift -------------------------------
    declared = {}     # (owner_fqn, canon) -> [(file, line)]
    type_decls = {}   # owner_fqn -> [(file, line)]

    for rel in sorted(docfiles):
        df = docfiles[rel]
        for b in df["blocks"]:
            owner_fqn = None
            if b.kind == "type":
                owner, err = resolve_decl_owner(index, b.decl_name)
                if err:
                    if in_scope_path(rel):
                        violations.append((rel, b.line, err))
                    continue
                if in_scope_fqn(owner.fqn):
                    if owner.kind != b.decl_kind:
                        violations.append((rel, b.line,
                                           "signature block kind [%s] does not "
                                           "match source kind [%s] for [%s]"
                                           % (b.decl_kind, owner.kind,
                                              owner.fqn)))
                owner_fqn = owner.fqn
                type_decls.setdefault(owner_fqn, []).append((rel, b.line))
                members = b.members
            else:
                if not rel.startswith(API_PREFIX):
                    if in_scope_path(rel):
                        violations.append((rel, b.line,
                                           "member signature block outside "
                                           "docs/reference/api/"))
                    continue
                owner_fqn, err = resolve_api_owner(index, rel)
                if err:
                    if in_scope_path(rel):
                        violations.append((rel, b.line, err))
                    continue
                members = b.members
            drift_scoped = in_scope_fqn(owner_fqn)
            for m in members:
                declared.setdefault((owner_fqn, m.canon), []).append(
                    (rel, b.line))
                t = index.types.get(owner_fqn)
                if (drift_scoped and t is not None
                        and m.canon not in t.member_canons):
                    violations.append((rel, b.line,
                                       "doc signature not found in source "
                                       "[%s] member [%s]"
                                       % (owner_fqn, m.name)))

    # ---- coverage (source -> doc), gated by pending -------------------
    if not manifest_missing:
        for fqn, t in index.types.items():
            if not in_scope_fqn(fqn):
                continue
            pend_slugs = slug_pending.get(fqn, set())
            type_pending = fqn in bare_pending or bool(pend_slugs)
            type_page, member_dir = expected_doc_paths(t)
            if not type_pending:
                if type_page not in docfiles:
                    violations.append((type_page, 0,
                                       "missing type page [%s]" % fqn))
                else:
                    ok = any(f == type_page for f, _ in
                             type_decls.get(fqn, []))
                    if not ok:
                        violations.append((type_page, 0,
                                           "type page lacks a matching "
                                           "'java signature' declaration [%s]"
                                           % fqn))
            for m in t.members:
                if fqn in bare_pending or m.slug in pend_slugs:
                    continue
                mpage = member_dir + m.slug + ".md"
                if mpage not in docfiles:
                    violations.append((mpage, 0,
                                       "missing member page [%s/%s]"
                                       % (fqn, m.slug)))
                    continue
                found = any(f == mpage
                            for f, _ in declared.get((fqn, m.canon), []))
                if not found:
                    violations.append((mpage, 0,
                                       "member page lacks the source "
                                       "signature [%s/%s]" % (fqn, m.slug)))
            # enum constants must appear in the enum type page
            if t.kind == "enum" and type_page in docfiles:
                text = docfiles[type_page]["text"]
                for cname, _cline in t.enum_constants:
                    if cname not in text:
                        violations.append((type_page, 0,
                                           "enum constant [%s] missing from "
                                           "type page" % cname))

    # ---- orphan pages under docs/reference/api/ ------------------------
    for rel in sorted(docfiles):
        if not rel.startswith(API_PREFIX):
            continue
        if not in_scope_path(rel):
            continue
        check_orphan_page(index, rel, violations)

    return index, docfiles, stats


def entry_str(fqn, slug):
    return fqn if slug is None else fqn + "/" + slug


def _parent_is_type_dir(index, dir_parts):
    """True when the last dir segment resolves to a manifest type in the
    preceding package path (i.e. the dir is a <Type>/ member dir)."""
    if not dir_parts:
        return False
    fqn = (package_fqn_for(dir_parts[:-1]) + "."
           + dir_parts[-1].replace("-", "."))
    return fqn in index.types


def check_orphan_page(index, rel, violations):
    """Orphan-page rules (section 01 D2). Appends violations."""
    rest = rel[len(API_PREFIX):]
    parts = rest.split("/")
    filename = parts[-1]
    if not filename.endswith(".md"):
        return
    stem = filename[:-3]
    dir_parts = parts[:-1]
    if stem == "README" and not _parent_is_type_dir(index, dir_parts):
        return
    # member page: .../<pkg>/<Type>/<slug>.md
    if dir_parts:
        tname = dir_parts[-1]
        fqn = package_fqn_for(dir_parts[:-1]) + "." + tname.replace("-", ".")
        t = index.types.get(fqn)
        if t is not None:
            if stem in t.slug_set:
                return
            violations.append((rel, 0,
                               "orphan member page: [%s] is not an expected "
                               "member slug of [%s]" % (stem, fqn)))
            return
    # type page: .../<pkg>/<Type>.md
    fqn = package_fqn_for(dir_parts) + "." + stem.replace("-", ".")
    if fqn in index.types:
        return
    violations.append((rel, 0,
                       "orphan page: [%s] is not a known type or member "
                       "page" % rel))


# ---------------------------------------------------------------------------
# CLI helpers
# ---------------------------------------------------------------------------

def repo_relative(path):
    return os.path.relpath(path, REPO_ROOT).replace(os.sep, "/")


def collect_java_files():
    items = []
    for dirpath, _dirs, files in os.walk(JAVA_SRC_DIR):
        for fn in sorted(files):
            if not fn.endswith(".java"):
                continue
            full = os.path.join(dirpath, fn)
            rel = repo_relative(full)
            try:
                with open(full, "r", encoding="utf-8") as fh:
                    items.append((rel, fh.read()))
            except OSError:
                continue
    items.sort(key=lambda x: x[0])
    return items


def read_repo_file(rel):
    full = os.path.join(REPO_ROOT, rel)
    try:
        with open(full, "r", encoding="utf-8") as fh:
            return fh.read()
    except OSError:
        return None


def collect_md_files(argv_files):
    items = []
    for f in argv_files:
        full = f if os.path.isabs(f) else os.path.join(REPO_ROOT, f)
        rel = repo_relative(full)
        try:
            with open(full, "r", encoding="utf-8") as fh:
                items.append((rel, fh.read()))
        except OSError as e:
            print("SKIP %s: %s" % (rel, e), file=sys.stderr)
    return items


def emit_pending(index, only=None):
    scope = None
    if only:
        scope = SRC_PACKAGE_PREFIX + only.replace("/", ".") + "."
    lines = []
    for fqn in sorted(index.types):
        if scope and not fqn.startswith(scope):
            continue
        t = index.types[fqn]
        if not t.members:
            lines.append(fqn)
        else:
            for m in sorted(t.members, key=lambda m: m.slug):
                lines.append("%s/%s" % (fqn, m.slug))
    return "\n".join(lines) + ("\n" if lines else "")


# ---------------------------------------------------------------------------
# Self-test harness (smoke subset; dg-01b extends the fixture list)
# ---------------------------------------------------------------------------

SELFTEST_JAVA_1 = """package io.github.dp3510.core.tools;
// java
import java.util.List;
// own

/** javadoc with public fakeMember() { } inside */
public class Foo<T> {

    // SECTION BANNER
    public static final int MAX_ITEMS = compute(1, 2);

    /**
     * Does a thing.
     */
    public void doThing(
        int alpha,
        String beta
    ) {
        int x = alpha + beta.length();
    }

    public <E> List<E> convert(
        List<E> input
    ) throws IllegalStateException;

    public Foo(
        String name
    ) {
    }

    private class Hidden {
        public void secretMethod() { }
    }

    private final Object LOCK = new Object() {
        @Override
        public String toString() { return "anon"; }
    };

    public void insideAnon() {
        Runnable r = new Runnable() {
            @Override
            public void run() { }
        };
        r.run();
    }

    private static int compute(int a, int b) { return a + b; }
}
"""

SELFTEST_DOCS_CLEAN = {
    "docs/reference/api/tools/Foo.md": """# Foo

```java signature
public class Foo {
}
```
""",
    "docs/reference/api/tools/Foo/do-thing.md": """# doThing

```java signature
public void doThing(int alpha, String beta) {
}
```
""",
    "docs/reference/api/tools/Foo/MAX_ITEMS.md": """# MAX_ITEMS

```java signature
public static final int MAX_ITEMS = compute(1, 2);
```
""",
    "docs/reference/api/tools/Foo/convert.md": """# convert

```java signature
public <E> List<E> convert(List<E> input) throws IllegalStateException;
```
""",
    "docs/reference/api/tools/Foo/constructor.md": """# constructor

```java signature
public Foo(String name) {
}
```
""",
    "docs/reference/api/tools/Foo/inside-anon.md": """# insideAnon

```java signature
public void insideAnon() {
}
```
""",
    "docs/reference/api/tools/README.md": "# tools\n",
}


def self_test():
    failures = []

    def check(name, ok, detail=""):
        print("%s %s%s" % ("PASS" if ok else "FAIL", name,
                          (" — " + detail) if detail and not ok else ""))
        if not ok:
            failures.append(name)

    def run(java, docs, manifest="", pending="", only=None):
        jitems = [("core/src/main/java/%s.java" % k, v)
                  for k, v in java.items()]
        mitems = list(docs.items())
        viols = []
        run_gate(jitems, mitems, manifest, pending, only, viols)
        return viols

    def msgs(viols):
        return ["%s:%d: %s" % (v[0], v[1], v[2]) for v in viols]

    # case 1: full clean coverage — multi-line params, field canon,
    # ctor slug, non-public nested + anonymous exclusion
    viols = run({"io/github/dp3510/core/tools/Foo": SELFTEST_JAVA_1},
                SELFTEST_DOCS_CLEAN,
                manifest="io.github.dp3510.core.tools.Foo\n",
                pending="")
    check("clean-coverage", not viols, "; ".join(msgs(viols)[:5]))

    # index-level assertions for case 1
    idx_viols = []
    idx = build_index([("core/src/main/java/io/github/dp3510/core/tools/Foo.java",
                        SELFTEST_JAVA_1)], idx_viols)
    foo = idx.types.get("io.github.dp3510.core.tools.Foo")
    slugs = sorted(m.slug for m in foo.members) if foo else []
    check("slugs", slugs == ["MAX_ITEMS", "constructor", "convert",
                             "do-thing", "inside-anon"], str(slugs))
    check("anon-excluded",
          all(m.name not in ("secretMethod", "toString", "run")
              for m in foo.members))
    field = [m for m in foo.members if m.kind == "field"][0]
    check("field-canon",
          field.canon == "publicstaticfinalintMAX_ITEMS=compute(1,2)",
          field.canon)
    meth = [m for m in foo.members if m.name == "doThing"][0]
    check("multiline-canon",
          meth.canon == "publicvoiddoThing(intalpha,Stringbeta)",
          meth.canon)

    # case 2: nested-type FQN + slug derivation via emit/list
    nested_java = """package io.github.dp3510.core.tools;
public class Outer {
    public static class Inner {
        public void getMemoryMXBean() { }
        public boolean isISOControl(int c) { return false; }
        public void runWorkload() { }
        public void runWorkload(int x) { }
    }
}
"""
    idx2 = build_index([("x/Outer.java", nested_java)], [])
    fqn = "io.github.dp3510.core.tools.Outer.Inner"
    inner = idx2.types.get(fqn)
    ok = inner is not None
    slugs2 = sorted(m.slug for m in inner.members) if inner else []
    check("nested-fqn", ok and "Outer.Inner" in fqn)
    check("slug-derivation",
          slugs2 == ["get-memory-mx-bean", "is-iso-control",
                     "run-workload", "run-workload-2"], str(slugs2))

    # case 3: block-kind grammar — member block outside reference/api FAILs,
    # plain ```java blocks are ignored
    viols = run({"io/github/dp3510/core/tools/Foo": SELFTEST_JAVA_1},
                {"docs/guides/example.md": """# Guide

```java signature
public void doThing(int alpha, String beta);
```

```java
public class NotASignature { }
```
"""},
                manifest="io.github.dp3510.core.tools.Foo\n",
                pending="io.github.dp3510.core.tools.Foo\n")
    check("member-block-outside-api",
          any("outside docs/reference/api" in m for m in msgs(viols)),
          "; ".join(msgs(viols)[:4]))

    # case 4: enum constants — new constant absent from type page FAILs
    enum_java = """package io.github.dp3510.core.tools;
public enum Color {
    RED,
    GREEN("g"),
    BLUE {
        public String getLabel() { return "b"; }
    };
    public String getLabel() { return name(); }
}
"""
    viols = run({"io/github/dp3510/core/tools/Color": enum_java},
                {"docs/reference/api/tools/Color.md": """# Color

```java signature
public enum Color {
}
```

Constants: RED, GREEN.
"""},
                manifest="io.github.dp3510.core.tools.Color\n",
                pending="io.github.dp3510.core.tools.Color\n")
    check("enum-constant-presence",
          any("BLUE" in m and "enum constant" in m for m in msgs(viols)),
          "; ".join(msgs(viols)[:4]))

    # case 5: protected members are first-class API (adjudicated
    # 2026-12-17) — collected with kind=protected semantics, pending lines,
    # member pages and drift checks identical to public members
    prot_java = """package io.github.dp3510.core.tools;
public class Prot {
    protected Prot() { }
    protected void hidden() { }
    protected int count = 3;
    public void shown() { }
}
"""
    idx3 = build_index([("x/Prot.java", prot_java)], [])
    prot = idx3.types.get("io.github.dp3510.core.tools.Prot")
    pslugs = sorted((m.slug, m.access, m.kind) for m in prot.members)
    check("protected-members",
          pslugs == [("constructor", "protected", "ctor"),
                     ("count", "protected", "field"),
                     ("hidden", "protected", "method"),
                     ("shown", "public", "method")], str(pslugs))
    pend3 = emit_pending(idx3)
    check("protected-pending-lines",
          all(s in pend3 for s in
              ("io.github.dp3510.core.tools.Prot/constructor",
               "io.github.dp3510.core.tools.Prot/hidden",
               "io.github.dp3510.core.tools.Prot/count",
               "io.github.dp3510.core.tools.Prot/shown")),
          pend3[:200])
    # protected member page with a `protected` signature block satisfies
    # coverage + drift exactly like a public one
    viols = run({"io/github/dp3510/core/tools/Prot": prot_java},
                {"docs/reference/api/tools/Prot/hidden.md":
                 "```java signature\nprotected void hidden() {\n}\n```\n"},
                manifest="io.github.dp3510.core.tools.Prot\n",
                pending=("io.github.dp3510.core.tools.Prot/constructor\n"
                         "io.github.dp3510.core.tools.Prot/count\n"
                         "io.github.dp3510.core.tools.Prot/shown\n"))
    check("protected-member-page", not viols,
          "; ".join(msgs(viols)[:5]))

    # case 5b: bare (modifier-less) interface field remains a FAIL tripwire
    iface_java = """package io.github.dp3510.core.tools;
public interface Iface {
    String BARE = "x";
    public void ok();
}
"""
    viols = run({"io/github/dp3510/core/tools/Iface": iface_java}, {},
                manifest="io.github.dp3510.core.tools.Iface\n",
                pending="io.github.dp3510.core.tools.Iface\n")
    check("bare-interface-field-tripwire",
          any("bare field" in m for m in msgs(viols))
          and not any("missing" in m for m in msgs(viols)),
          "; ".join(msgs(viols)[:5]))

    # case 6: pending suppression — bare FQN suppresses type+member pages
    viols = run({"io/github/dp3510/core/tools/Foo": SELFTEST_JAVA_1}, {},
                manifest="io.github.dp3510.core.tools.Foo\n",
                pending="io.github.dp3510.core.tools.Foo\n")
    check("pending-bare-suppression", not viols,
          "; ".join(msgs(viols)[:4]))

    # case 7: member-level pending suppresses one member only
    viols = run({"io/github/dp3510/core/tools/Foo": SELFTEST_JAVA_1},
                {"docs/reference/api/tools/Foo/convert.md":
                 "```java signature\npublic <E> List<E> convert(\n"
                 "    List<E> input\n) throws IllegalStateException;\n```\n"},
                manifest="io.github.dp3510.core.tools.Foo\n",
                pending=("io.github.dp3510.core.tools.Foo/do-thing\n"
                         "io.github.dp3510.core.tools.Foo/MAX_ITEMS\n"
                         "io.github.dp3510.core.tools.Foo/constructor\n"
                         "io.github.dp3510.core.tools.Foo/inside-anon\n"))
    check("pending-slug-suppression", not viols,
          "; ".join(msgs(viols)[:6]))

    print("self-test: %s" % ("OK" if not failures
                             else "%d failure(s): %s"
                             % (len(failures), ", ".join(failures))))
    return 0 if not failures else 1


# ---------------------------------------------------------------------------
# main
# ---------------------------------------------------------------------------

def main(argv):
    md_files = []
    only = None
    mode = "check"
    i = 1
    while i < len(argv):
        a = argv[i]
        if a == "--self-test":
            mode = "self-test"
        elif a == "--list-types":
            mode = "list-types"
        elif a == "--emit-pending":
            mode = "emit-pending"
        elif a == "--only":
            i += 1
            only = argv[i] if i < len(argv) else ""
        elif a.startswith("--"):
            print("unknown flag [%s]" % a, file=sys.stderr)
            return 2
        else:
            md_files.append(a)
        i += 1

    if mode == "self-test":
        return self_test()

    java_items = collect_java_files()

    if mode == "list-types":
        violations = []
        index = build_index(java_items, violations)
        scope = None
        if only:
            scope = SRC_PACKAGE_PREFIX + only.replace("/", ".") + "."
        for fqn in sorted(index.types):
            if scope and not fqn.startswith(scope):
                continue
            print(fqn)
        return 0

    if mode == "emit-pending":
        violations = []
        index = build_index(java_items, violations)
        sys.stdout.write(emit_pending(index, only))
        return 0

    # gate run
    md_items = collect_md_files(md_files)
    manifest_text = read_repo_file(MANIFEST_FILE)
    pending_text = read_repo_file(PENDING_FILE)
    violations = []
    index, docfiles, stats = run_gate(java_items, md_items, manifest_text,
                                      pending_text, only, violations)

    # Source-level violations (tripwires, unbalanced declarations, slug
    # collisions) are global anomalies and are always reported; all
    # FQN/path-keyed checks were already scoped inside run_gate.
    if violations:
        print("check-api-surface: %d violation(s):" % len(violations))
        for v in violations:
            if len(v) == 3:
                rel, line, msg = v
            else:
                rel, line, msg = v[0], v[1], v[2]
            loc = "%s:%d" % (rel, line) if line else rel
            print("  %s: %s" % (loc, msg))
        return 1
    print("check-api-surface: OK (%d types, %d members, %d md files, "
          "%d pending lines)" % (stats["types"], stats["members"],
                                  stats["files"], stats["pending"]))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
