package io.github.dp3510.core.config;
// java
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;
// mvn
// core
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// DotConfParser — the universal hand-rolled .conf parser for the
// DP-3510 two-layer configs contract (build-architecture-standard
// step S2), implementing the §2.5 grammar table EXACTLY
// (normative; deliberately NOT java.util.Properties, which cannot
// express single quotes, has no duplicate detection and diverges
// from docker .env escape rules):
//
//   blank lines / '#' comments        ignored anywhere a key is not expected
//   KEY=VALUE                         KEY = [A-Za-z_][A-Za-z0-9_]*, whitespace
//                                     around '=' trimmed
//   inline comments                   unquoted only: a '#' at the start of
//                                     the value or preceded by whitespace
//                                     begins the comment (docker-compose
//                                     rule — "va#l" keeps the '#', "va # l"
//                                     yields "va"); '#' inside quotes is
//                                     literal
//   'single quotes'                   literal, no escapes, may contain
//                                     '#', '=', spaces
//   "double quotes"                   literal except \" -> " and \\ -> \\;
//                                     every other backslash sequence stays
//                                     literal (\n remains backslash-n)
//   unquoted value                    trimmed; interior spaces kept
//   export KEY=VALUE                  accepted, "export " prefix stripped
//                                     (docker compat; requires a word
//                                     boundary — "exportFOO=1" is a key)
//   KEY= (empty)                      key present with "" — DISTINCT from
//                                     absent for file-merge purposes
//   duplicate key in file             ERROR -> whole file rejected
//   malformed line                    ERROR -> whole file rejected
//   BOM / CRLF                        UTF-8 BOM stripped; \r\n and \n
//                                     both accepted
//   non-UTF8 bytes                    ERROR -> file rejected
//
// All-or-nothing per file: a single malformed line or duplicate rejects
// the WHOLE file — the caller (DotConfOverlay) fails the entire
// overlay build on any file error, so no partial config ever applies
// (the §2.4 torn-file discipline: "no partial apply, ever").
//
// Values are returned verbatim — they may carry secret material; the
// parser never logs file contents and callers must never log values.
public final class DotConfParser {

    // CONSTANTS
    private static final Pattern KEY_PATTERN =
        Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    private DotConfParser() { }

    // PARSE — read + parse one .conf file. A missing/unreadable file or
    // invalid UTF-8 is an honest error result; an empty file yields an
    // empty map (not an error).
    public static ProcessingResult<Map<String, String>> parseFile(
        Path file
    ) {
        try {
            return parse(file.getFileName().toString(), Files.readAllBytes(file));
        }
        catch (IOException | RuntimeException e) {
            return ProcessingResult.error(LogStatus.ERROR,
                "Cannot read the .conf file [" + file + "].", e, Map.of());
        }
    }

    // PARSE — decode (strict UTF-8, BOM stripped) + parse content.
    // fileName is used only in diagnostics — never logged with values.
    public static ProcessingResult<Map<String, String>> parse(
        String fileName,
        byte[] bytes
    ) {
        try {
            if (bytes == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "The .conf file [" + fileName + "] has no content.", Map.of());

            String text;
            try {
                text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
            }
            catch (CharacterCodingException e) {
                return ProcessingResult.error(LogStatus.ERROR,
                    "The .conf file [" + fileName + "] is not valid UTF-8.", e, Map.of());
            }

            // UTF-8 BOM (EF BB BF) decodes to U+FEFF — strip it once
            if (text.startsWith("\uFEFF"))
                text = text.substring(1);

            Map<String, String> values = new LinkedHashMap<>();
            String[] lines = text.split("\n", -1);

            for (int i = 0; i < lines.length; i++) {
                String raw = lines[i];
                if (raw.endsWith("\r"))
                    raw = raw.substring(0, raw.length() - 1);

                ProcessingResult<String[]> lineResult =
                    parseLine(fileName, i + 1, raw);

                if (lineResult == null || !lineResult.getSuccess()) {
                    if (lineResult != null && !lineResult.getSuccess())
                        return ProcessingResult.error(LogStatus.ERROR,
                            "The .conf file [" + fileName + "] line [" + (i + 1)
                                + "] is malformed: " + lineResult.getMessage(), Map.of());

                    continue; // blank/comment line — skipped
                }

                String[] pair = lineResult.getData();
                if (pair == null)
                    continue;

                // duplicate key in ONE file -> whole file rejected
                if (values.containsKey(pair[0]))
                    return ProcessingResult.error(LogStatus.ERROR,
                        "The .conf file [" + fileName + "] sets the key ["
                            + pair[0] + "] more than once.", Map.of());

                values.put(pair[0], pair[1]);
            }

            return ProcessingResult.success(LogStatus.INFO,
                "The .conf file [" + fileName + "] parsed "
                    + values.size() + " key(s).", values);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while parsing the .conf file [" + fileName + "].", e, Map.of());
        }
    }

    // LINE — one physical line -> {key, value}, or a success result
    // carrying no data for blank/comment/export-only lines, or an
    // error result for a malformed line.
    private static ProcessingResult<String[]> parseLine(
        String fileName,
        int lineNumber,
        String raw
    ) {
        // trimming the whole line is safe: keys cannot start with
        // whitespace and unquoted/quoted values keep their interior
        String line = raw.trim();

        if (line.isEmpty() || line.startsWith("#"))
            return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                "blank/comment line skipped", null);

        String rest = line;

        // docker compat: "export KEY=VALUE" — the prefix is stripped
        // only on a word boundary so "exportFOO=1" stays a plain key
        if (rest.startsWith("export")
            && rest.length() > "export".length()
            && Character.isWhitespace(rest.charAt("export".length()))) {
            rest = rest.substring("export".length()).trim();

            if (rest.isEmpty() || rest.startsWith("#"))
                return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                    "export-only line skipped", null);
        }

        int equals = rest.indexOf('=');
        if (equals < 0)
            return ProcessingResult.error(LogStatus.ERROR,
                "expected KEY=VALUE");

        String key = rest.substring(0, equals).trim();
        if (!KEY_PATTERN.matcher(key).matches())
            return ProcessingResult.error(LogStatus.ERROR,
                "invalid key [" + key + "] — expected [A-Za-z_][A-Za-z0-9_]*");

        String spec = rest.substring(equals + 1);
        ProcessingResult<String> valueResult = parseValue(spec);

        if (valueResult == null || !valueResult.getSuccess())
            return ProcessingResult.error(LogStatus.ERROR,
                valueResult != null && valueResult.getMessage() != null
                    ? valueResult.getMessage() : "unparsable value");

        return ProcessingResult.success(LogStatus.INFO,
            "key parsed", new String[] { key, valueResult.getData() });
    }

    // VALUE — the text after '=' -> the parsed value. Quoting rules
    // per the §2.5 grammar table; returns "" for KEY=/KEY=<spaces>.
    private static ProcessingResult<String> parseValue(
        String spec
    ) {
        int n = spec.length();
        int i = 0;

        while (i < n && (spec.charAt(i) == ' ' || spec.charAt(i) == '\t'))
            i++;

        if (i >= n)
            return ProcessingResult.success(LogStatus.INFO, "empty value", "");

        char first = spec.charAt(i);

        if (first == '\'') {
            int close = spec.indexOf('\'', i + 1);
            if (close < 0)
                return ProcessingResult.error(LogStatus.ERROR,
                    "unterminated single-quoted value");

            String tail = spec.substring(close + 1).trim();
            if (!tail.isEmpty() && !tail.startsWith("#"))
                return ProcessingResult.error(LogStatus.ERROR,
                    "unexpected characters after the closing single quote");

            return ProcessingResult.success(LogStatus.INFO, "single-quoted value",
                spec.substring(i + 1, close));
        }

        if (first == '"') {
            StringBuilder value = new StringBuilder();
            int j = i + 1;
            boolean closed = false;

            while (j < n) {
                char ch = spec.charAt(j);

                if (ch == '"') {
                    closed = true;
                    j++;
                    break;
                }

                // \" -> " and \\ -> \\; every other backslash stays
                // literal (the next char is processed normally)
                if (ch == '\\' && j + 1 < n) {
                    char next = spec.charAt(j + 1);
                    if (next == '"' || next == '\\') {
                        value.append(next);
                        j += 2;
                        continue;
                    }
                }

                value.append(ch);
                j++;
            }

            if (!closed)
                return ProcessingResult.error(LogStatus.ERROR,
                    "unterminated double-quoted value");

            String tail = spec.substring(j).trim();
            if (!tail.isEmpty() && !tail.startsWith("#"))
                return ProcessingResult.error(LogStatus.ERROR,
                    "unexpected characters after the closing double quote");

            return ProcessingResult.success(LogStatus.INFO, "double-quoted value",
                value.toString());
        }

        // unquoted — '#' begins an inline comment at the value start
        // or after whitespace (docker-compose rule); otherwise it is
        // a literal character. Trailing whitespace is trimmed,
        // interior spaces are kept.
        int end = n;
        for (int k = i; k < n; k++) {
            char ch = spec.charAt(k);
            if (ch == '#' && (k == i || Character.isWhitespace(spec.charAt(k - 1)))) {
                end = k;
                break;
            }
        }

        return ProcessingResult.success(LogStatus.INFO, "unquoted value",
            spec.substring(i, end).trim());
    }
}
