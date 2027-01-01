package io.github.dp3510.core.config;
// java
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
// mvn
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.ObjectMapper;
// own
import io.github.dp3510.core.interfaces.variables.LxVarFileParserInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// JsonVarFileParser — the "json" format: a FLAT JSON object of
// string-valued variables. Grammar:
//
//   { "KEY": "value", ... }   the root MUST be an object; every
//                             field name is a variable key (any
//                             non-blank JSON string — var keys are
//                             not restricted to the shell pattern),
//                             every value MUST be a JSON string —
//                             numbers, booleans, null, nested
//                             objects/arrays are REJECTED honestly
//   duplicate field name       ERROR -> whole file rejected
//                             (tracked explicitly — tree parsing
//                             would silently keep the last value)
//   malformed JSON / unreadable file   ERROR -> file rejected
//
// Streaming parse (never a tree): values are read straight out of
// the parser, bounded by the file size, and the file's own bytes are
// the only copy. All-or-nothing per file. Values may carry secret
// material — never logged.
public final class JsonVarFileParser implements LxVarFileParserInt {

    // ObjectMapper is thread-safe for reads once configured; the
    // parser runs during bootstrap BEFORE ModuleManager seeds its
    // own mapper, so the parser owns a private instance
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    public String formatId() {
        return "json";
    }

    @Override
    public ProcessingResult<Map<String, String>> parseFile(
        Path file
    ) {
        String fileName = file == null ? "<null>" : file.getFileName().toString();
        JsonParser parser = null;

        try {
            if (file == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot parse a null variable file.", Map.of());

            if (!Files.isRegularFile(file))
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot read the variable file [" + file + "]: not a regular file.", Map.of());

            byte[] bytes;
            try {
                bytes = Files.readAllBytes(file);
            }
            catch (IOException | RuntimeException e) {
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot read the variable file [" + file + "].", e, Map.of());
            }

            if (bytes == null || bytes.length == 0)
                return ProcessingResult.error(LogStatus.ERROR,
                    "The variable file [" + fileName + "] has no content.", Map.of());

            Map<String, String> values = new LinkedHashMap<>();
            Set<String> seen = new HashSet<>();

            parser = MAPPER.createParser(bytes);

            JsonToken first = parser.nextToken();
            if (first != JsonToken.START_OBJECT)
                return ProcessingResult.error(LogStatus.ERROR,
                    "The variable file [" + fileName
                        + "] must contain a flat JSON object.", Map.of());

            while (true) {
                JsonToken token = parser.nextToken();

                if (token == null)
                    return ProcessingResult.error(LogStatus.ERROR,
                        "The variable file [" + fileName
                            + "] is truncated: unterminated object.", Map.of());

                if (token == JsonToken.END_OBJECT)
                    break;

                if (token != JsonToken.PROPERTY_NAME)
                    return ProcessingResult.error(LogStatus.ERROR,
                        "The variable file [" + fileName
                            + "] has an unexpected token inside the object.", Map.of());

                String key = parser.currentName();
                if (key == null || key.isBlank())
                    return ProcessingResult.error(LogStatus.ERROR,
                        "The variable file [" + fileName
                            + "] has a blank field name.", Map.of());

                if (!seen.add(key))
                    return ProcessingResult.error(LogStatus.ERROR,
                        "The variable file [" + fileName + "] sets the key ["
                            + key + "] more than once.", Map.of());

                JsonToken valueToken = parser.nextToken();
                if (valueToken != JsonToken.VALUE_STRING)
                    return ProcessingResult.error(LogStatus.ERROR,
                        "The variable file [" + fileName + "] key [" + key
                            + "] must map to a JSON string — numbers,"
                            + " booleans, null and nested values are"
                            + " not supported.", Map.of());

                String value = parser.getString();
                values.put(key, value == null ? "" : value);
            }

            // trailing content after the root object is a parse error
            if (parser.nextToken() != null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "The variable file [" + fileName
                        + "] has content after the root object.", Map.of());

            return ProcessingResult.success(LogStatus.INFO,
                "The variable file [" + fileName + "] parsed "
                    + values.size() + " key(s).", values);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while parsing the variable file [" + fileName + "].", e, Map.of());
        }
        finally {
            if (parser != null) {
                try {
                    parser.close();
                }
                catch (Exception ignored) {
                    // close failure on a completed parse is immaterial
                }
            }
        }
    }
}
