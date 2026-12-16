#!/usr/bin/env node
/**
 * Mermaid fenced-block syntax check for DP-3510/core (doc-05, decision D25).
 *
 * Extracts every ```mermaid fenced code block from the given markdown files and
 * renders each one with @mermaid-js/mermaid-cli (mmdc). Any block that fails to
 * parse/render is reported as file:line and fails the check.
 *
 * Usage: node check-mermaid.mjs <repo-relative-md-file>...
 * Run `npm install` in tools/docs first (provides node_modules/.bin/mmdc).
 */
import { spawnSync } from "node:child_process";
import { existsSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const SCRIPT_DIR = dirname(fileURLToPath(import.meta.url));
const REPO_ROOT = resolve(SCRIPT_DIR, "..", "..");
const PUPPETEER_CONFIG = join(SCRIPT_DIR, "puppeteer-config.json");

// Prefer the locally installed binary; fall back to PATH (npm-script context).
const MMDC_CANDIDATES = [
  join(SCRIPT_DIR, "node_modules", ".bin", "mmdc"),
  "mmdc",
];
const MMDC = MMDC_CANDIDATES.find((c) => c === "mmdc" || existsSync(c));

const FENCE_RE = /^ {0,3}(?:>\s*)*(```|~~~)\s*mermaid\s*$/;
const ANY_FENCE_RE = /^ {0,3}(?:>\s*)*(```|~~~)/;

function* mermaidBlocks(lines) {
  let inBlock = false;
  let fenceChar = null;
  let startLine = 0;
  let buf = [];
  for (let i = 0; i < lines.length; i++) {
    const line = lines[i];
    const fence = ANY_FENCE_RE.exec(line);
    if (!inBlock) {
      if (FENCE_RE.test(line)) {
        inBlock = true;
        fenceChar = line.trimStart()[0];
        startLine = i + 1;
        buf = [];
      }
      continue;
    }
    if (fence && fence[1][0] === fenceChar) {
      yield { startLine, text: buf.join("\n") };
      inBlock = false;
      buf = [];
      continue;
    }
    buf.push(line);
  }
  if (inBlock) {
    // Unterminated fence — still validate what was captured, flagged by line.
    yield { startLine, text: buf.join("\n") };
  }
}

function main(argv) {
  const files = argv.slice(2);
  if (!MMDC) {
    console.error("check-mermaid: mmdc not found — run `npm install` in tools/docs first.");
    return 2;
  }

  const tmp = mkdtempSync(join(tmpdir(), "core-docs-mermaid-"));
  const failures = [];
  let checked = 0;

  try {
    for (const rel of files) {
      const src = join(REPO_ROOT, rel);
      let lines;
      try {
        lines = readFileSync(src, "utf8").split("\n");
      } catch (e) {
        console.error(`SKIP ${rel}: ${e.message}`);
        continue;
      }
      for (const block of mermaidBlocks(lines)) {
        checked++;
        const id = `${checked}`;
        const mmd = join(tmp, `${id}.mmd`);
        const svg = join(tmp, `${id}.svg`);
        writeFileSync(mmd, block.text + "\n", "utf8");
        const res = spawnSync(
          MMDC,
          ["-i", mmd, "-o", svg, "-b", "transparent", "-q", "-p", PUPPETEER_CONFIG],
          { encoding: "utf8", timeout: 120000 },
        );
        if (res.status !== 0 || res.error) {
          const detail = (res.stderr || res.stdout || res.error?.message || "unknown error")
            .toString()
            .trim()
            .split("\n")
            .slice(0, 4)
            .join(" | ");
          failures.push(`${rel}:${block.startLine}: ${detail}`);
        }
      }
    }
  } finally {
    rmSync(tmp, { recursive: true, force: true });
  }

  if (failures.length) {
    console.log(`check-mermaid: ${failures.length} invalid mermaid block(s):`);
    for (const f of failures) console.log(`  ${f}`);
    return 1;
  }
  console.log(`check-mermaid: OK (${checked} block(s) in ${files.length} files)`);
  return 0;
}

process.exit(main(process.argv));
