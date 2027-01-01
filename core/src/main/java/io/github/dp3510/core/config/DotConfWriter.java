package io.github.dp3510.core.config;
// java
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
// mvn
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// DotConfWriter — the UNIVERSAL runtime config EDIT path
// (build-architecture-standard step S4; PLAN §2.2/§2.4), the write
// half of the SDK .conf machinery: writes ONE key=value pair into
// the USER OVERLAY .conf file — never the shipped configs/ dir (the
// read-only contract: /opt/<app>/configs is root-owned in installed
// mode and dpkg-conffile-managed; the whole point of the two-layer
// design is that edits land in the writable in-tree overlay layer —
// <app>/config-overlay/ — only). The app injects its DotConfSpec;
// the mechanism is identical across apps.
//
//   TARGET FILE — resolved through the SAME manifest the loader
//            uses (spec.filePrefixes() — the uniqueness partition):
//            a key legally belongs to exactly one *.conf RELATIVE
//            PATH, so UI_LAB_* writes land in
//            ui-component-lab/ui-component-lab.conf, core knobs in
//            core/<module>.conf, etc. Nested manifest paths mirror
//            the shipped subdir layout under the overlay dir —
//            configs/core/x.conf <-> config-overlay/core/x.conf —
//            and the parent dir is created on demand. A key
//            matching NO manifest prefix is an honest error —
//            writing it would produce a file the loader ignores.
//
//   DENYLIST — the loader's exception keys (spec.exceptionKeys())
//            are REJECTED outright: they bypass module snapshots by
//            design, so a .conf line for them would pretend to
//            reload. Same set the loader WARN+drops on read.
//
//   VALIDATION — the existing target file is parsed through
//            DotConfParser BEFORE any write: a malformed or torn
//            overlay file is an honest error and is left untouched
//            (never compounded by a partial edit). The written line
//            itself is grammar-correct by construction: the value
//            is double-quoted with \" and \\ escaped, so '#', '=',
//            spaces and quotes round-trip verbatim through the §2.5
//            parser. Values containing CR/LF are rejected — they
//            cannot exist inside one .conf line.
//
//   UNIQUENESS — an existing KEY= line in the target file is
//            REPLACED in place (comments, ordering and every other
//            line preserved byte-for-byte); a second set of the same
//            key can never create an in-file duplicate. A key that
//            exists only in the SHIPPED file of the same relative path is
//            the sanctioned override channel — the overlay write is
//            exactly how an installed user changes a shipped
//            default.
//
//   AUTO-CREATE — a missing overlay dir/file is created with a
//            header comment naming the spec's edit/reload commands;
//            the write is atomic (temp file + move,
//            REPLACE_EXISTING; falls back to a plain move where
//            atomic rename is unsupported) so a crash mid-write can
//            never leave a torn file the loader would reject.
//
//   SECRETS — .conf knob values stay String — the same
//            representation the LxVariablesInt layer itself uses.
//            File contents and values are NEVER logged.
public final class DotConfWriter {

    // CONSTANTS
    private static final Pattern KEY_PATTERN =
        Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    private DotConfWriter() { }

    // SET — resolve the live dir seams through the spec (same
    // sysprop/in-tree resolution the loader uses) and write the key
    // into the user overlay.
    public static ProcessingResult<Path> setValue(
        String key,
        String value,
        DotConfSpec spec
    ) {
        return setValue(key, value,
            DotConfOverlay.shippedDir(spec),
            DotConfOverlay.overlayDir(ModuleManager.getVariables(), spec),
            spec);
    }

    // SET — explicit dirs (hermetic tests, custom launchers). The
    // shippedDir parameter is accepted for symmetry with the loader
    // seam and future provenance reporting; the write itself NEVER
    // touches it — the overlay dir is the only writable layer.
    public static ProcessingResult<Path> setValue(
        String key,
        String value,
        Path shippedDir,
        Path overlayDir,
        DotConfSpec spec
    ) {
        try {
            // ---- key validation -------------------------------------
            if (key == null || !KEY_PATTERN.matcher(key).matches())
                return ProcessingResult.error(LogStatus.ERROR,
                    "Invalid config key [" + key + "] — expected"
                        + " [A-Za-z_][A-Za-z0-9_]*.");

            if (value == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot write the config key [" + key
                        + "] without a value (pass an empty string"
                        + " for KEY=).");

            if (value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot write the config key [" + key
                        + "]: values cannot contain CR/LF — one"
                        + " .conf line carries one value.");

            if (spec == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot write the config key [" + key
                        + "]: no DotConfSpec was supplied.");

            // ---- manifest + denylist resolution ---------------------
            if (spec.exceptionKeys().contains(key))
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot write the exception key [" + key
                        + "]: launcher/path seams are consumed outside"
                        + " the config-module machinery and cannot be"
                        + " .conf-edited (the loader drops them too).");

            String fileName = null;
            for (Map.Entry<String, Set<String>> entry
                : spec.filePrefixes().entrySet()) {
                for (String prefix : entry.getValue()) {
                    if (key.startsWith(prefix)) {
                        fileName = entry.getKey();
                        break;
                    }
                }
                if (fileName != null)
                    break;
            }

            if (fileName == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot write the config key [" + key
                        + "]: no managed .conf file owns it (the"
                        + " per-layer prefix manifest is the only"
                        + " writable key space).");

            if (overlayDir == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot write the config key [" + key
                        + "]: no user overlay directory is resolvable"
                        + " (set -D" + spec.overlayDirProperty()
                        + " or -D" + spec.configDirProperty()
                        + "=<app>/configs for the in-tree"
                        + " <parent>/" + spec.overlayDirName()
                        + " default).");

            Path target = overlayDir.resolve(fileName);

            String header = "# " + fileName + " — user overlay written by "
                + spec.editCommand() + "; the shipped defaults live in"
                + " the app's configs/ dir and this file overrides"
                + " per key. Edited by hand or by the command — "
                + spec.reloadCommand() + " applies changes.\n";

            return setValueInFile(key, value, target, header);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while writing the .conf overlay.", e);
        }
    }

    // SET-IN-FILE — the spec-free write core shared by the manifest
    // overlay path above and core's built-in runtime.conf
    // (RuntimeConfFile, written by "$ var-sync" for variables no spec
    // manifest claims). Validates the key/value pair, validates an
    // existing target through DotConfParser BEFORE touching it,
    // replaces the KEY= line in place or appends it, and commits via
    // same-dir temp file + atomic move. `createdFileHeader` is the
    // comment block prepended when the file does not exist yet.
    public static ProcessingResult<Path> setValueInFile(
        String key,
        String value,
        Path target,
        String createdFileHeader
    ) {
        try {
            // ---- key validation -------------------------------------
            if (key == null || !KEY_PATTERN.matcher(key).matches())
                return ProcessingResult.error(LogStatus.ERROR,
                    "Invalid config key [" + key + "] — expected"
                        + " [A-Za-z_][A-Za-z0-9_]*.");

            if (value == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot write the config key [" + key
                        + "] without a value (pass an empty string"
                        + " for KEY=).");

            if (value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot write the config key [" + key
                        + "]: values cannot contain CR/LF — one"
                        + " .conf line carries one value.");

            if (target == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot write the config key [" + key
                        + "]: no target file was supplied.");

            // ---- existing file: validate BEFORE touching -------------
            String existing = null;
            if (Files.isRegularFile(target)) {
                byte[] bytes;
                try {
                    bytes = Files.readAllBytes(target);
                }
                catch (IOException e) {
                    return ProcessingResult.error(LogStatus.ERROR,
                        "Cannot read the existing file [" + target
                            + "] — refusing to edit it.", e);
                }

                ProcessingResult<Map<String, String>> parsed =
                    DotConfParser.parse(target.getFileName().toString(), bytes);

                if (parsed == null || !parsed.getSuccess())
                    return ProcessingResult.error(LogStatus.ERROR,
                        "Cannot write the config key [" + key
                            + "]: the existing file [" + target
                            + "] is malformed"
                            + (parsed != null && parsed.getMessage() != null
                                ? " (" + parsed.getMessage() + ")" : "")
                            + " — fix or remove it first; nothing was written.");

                existing = new String(bytes, StandardCharsets.UTF_8);
            }

            // ---- compose the new content ------------------------------
            String line = key + "=" + quoteValue(value);
            String content;

            if (existing == null) {
                content = (createdFileHeader == null ? "" : createdFileHeader)
                    + line + "\n";
            }
            else {
                content = replaceOrAppend(existing, key, line);
            }

            // ---- atomic write -----------------------------------------
            // the temp file stays in the SAME dir so the atomic move
            // never crosses filesystems
            Path targetDir = target.getParent() == null
                ? target.toAbsolutePath().getParent() : target.getParent();
            Files.createDirectories(targetDir);

            Path tmp = Files.createTempFile(
                targetDir, "." + target.getFileName() + ".", ".tmp");
            try {
                Files.write(tmp, content.getBytes(StandardCharsets.UTF_8));

                try {
                    Files.move(tmp, target,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
                }
                catch (AtomicMoveNotSupportedException e) {
                    Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
            catch (IOException | RuntimeException e) {
                try {
                    Files.deleteIfExists(tmp);
                }
                catch (IOException ignored) { }

                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot write the file [" + target + "].", e);
            }

            return ProcessingResult.success(LogStatus.INFO,
                "The config key [" + key + "] was written to [" + target + "].",
                target);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while writing the .conf file.", e);
        }
    }

    // CONTENT — replace the existing KEY= line in place (every other
    // line, comment and line ending preserved byte-for-byte) or
    // append the new line at EOF with a guaranteed trailing newline.
    // `line` is the fully composed KEY="value" text WITHOUT terminator.
    private static String replaceOrAppend(
        String text,
        String key,
        String line
    ) {
        int pos = 0;

        while (pos <= text.length()) {
            int nl = text.indexOf('\n', pos);
            int end = nl < 0 ? text.length() : nl;

            String raw = text.substring(pos, end);
            boolean crlf = raw.endsWith("\r");
            String content = crlf ? raw.substring(0, raw.length() - 1) : raw;

            if (isKeyLine(content, key)) {
                StringBuilder out = new StringBuilder(text.length() + 8);
                out.append(text, 0, pos);
                out.append(line);
                if (crlf)
                    out.append('\r');
                // keep the original '\n' terminator when present;
                // an EOF line without one gains a terminator
                out.append(nl >= 0 ? text.substring(nl) : "\n");

                return out.toString();
            }

            if (nl < 0)
                break;

            pos = nl + 1;
        }

        // key absent — append at EOF
        StringBuilder out = new StringBuilder(text);
        if (out.length() > 0 && out.charAt(out.length() - 1) != '\n')
            out.append('\n');
        out.append(line).append('\n');

        return out.toString();
    }

    // LINE — does this physical line declare `key`? Mirrors the §2.5
    // parser's own recognition (trim, '#' comments, 'export ' prefix,
    // KEY= split, trimmed key) — the file was already validated by
    // DotConfParser, so no malformed-line branch is needed here.
    private static boolean isKeyLine(
        String content,
        String key
    ) {
        String trimmed = content.trim();

        if (trimmed.isEmpty() || trimmed.startsWith("#"))
            return false;

        String rest = trimmed;
        if (rest.startsWith("export")
            && rest.length() > "export".length()
            && Character.isWhitespace(rest.charAt("export".length())))
            rest = rest.substring("export".length()).trim();

        int equals = rest.indexOf('=');
        if (equals < 0)
            return false;

        return rest.substring(0, equals).trim().equals(key);
    }

    // VALUE — double-quote with the §2.5 escape pair (\" and \\); every
    // other character — '#', '=', spaces, single quotes — is literal
    // inside double quotes, so the line round-trips verbatim.
    private static String quoteValue(
        String value
    ) {
        StringBuilder out = new StringBuilder(value.length() + 2);
        out.append('"');

        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch == '"' || ch == '\\')
                out.append('\\');
            out.append(ch);
        }

        out.append('"');
        return out.toString();
    }
}
