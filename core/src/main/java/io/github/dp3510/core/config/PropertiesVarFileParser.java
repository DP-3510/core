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
// mvn
// own
import io.github.dp3510.core.interfaces.variables.LxVarFileParserInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// PropertiesVarFileParser — the "properties" format: a FLAT subset
// of java.util.Properties for variable files. Grammar:
//
//   blank lines / '#' / '!' comments   ignored
//   KEY=VALUE or KEY:VALUE             whitespace around the
//                                      separator trimmed; the value
//                                      is the literal remainder,
//                                      trimmed — NO quoting, NO
//                                      escape processing, NO line
//                                      continuations, NO nested
//                                      sections (a .properties file
//                                      is flat key/value only)
//   KEY VALUE (space separator)        NOT supported — ambiguous
//                                      with values containing spaces
//   duplicate key in file              ERROR -> whole file rejected
//   malformed line (no separator)      ERROR -> whole file rejected
//   BOM / CRLF / non-UTF8              BOM stripped; \r\n and \n
//                                      accepted; invalid UTF-8
//                                      rejects the file
//
// Deliberately NOT java.util.Properties.load: that API cannot detect
// duplicate keys (last wins silently), reads ISO-8859-1, and applies
// escape/continuation rules the var store does not want. All-or-
// nothing per file, same discipline as DotConfParser. Values may
// carry secret material — never logged.
public final class PropertiesVarFileParser implements LxVarFileParserInt {

    @Override
    public String formatId() {
        return "properties";
    }

    @Override
    public ProcessingResult<Map<String, String>> parseFile(
        Path file
    ) {
        String fileName = file == null ? "<null>" : file.getFileName().toString();
        try {
            if (file == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot parse a null variable file.", Map.of());

            byte[] bytes;
            try {
                bytes = Files.readAllBytes(file);
            }
            catch (IOException | RuntimeException e) {
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot read the variable file [" + file + "].", e, Map.of());
            }

            if (bytes == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "The variable file [" + fileName + "] has no content.", Map.of());

            String text;
            try {
                text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
            }
            catch (CharacterCodingException e) {
                return ProcessingResult.error(LogStatus.ERROR,
                    "The variable file [" + fileName + "] is not valid UTF-8.", e, Map.of());
            }

            if (text.startsWith("\uFEFF"))
                text = text.substring(1);

            Map<String, String> values = new LinkedHashMap<>();
            String[] lines = text.split("\n", -1);

            for (int i = 0; i < lines.length; i++) {
                String raw = lines[i];
                if (raw.endsWith("\r"))
                    raw = raw.substring(0, raw.length() - 1);

                String line = raw.trim();
                if (line.isEmpty() || line.startsWith("#") || line.startsWith("!"))
                    continue;

                // first '=' or ':' wins as the separator — '=' is
                // checked first so "KEY=a:b" keeps ":b" in the value
                int equals = line.indexOf('=');
                int colon = line.indexOf(':');
                int separator;
                if (equals < 0)
                    separator = colon;
                else if (colon < 0)
                    separator = equals;
                else
                    separator = Math.min(equals, colon);

                if (separator < 0)
                    return ProcessingResult.error(LogStatus.ERROR,
                        "The variable file [" + fileName + "] line [" + (i + 1)
                            + "] is malformed: expected KEY=VALUE or KEY:VALUE.", Map.of());

                String key = line.substring(0, separator).trim();
                if (key.isEmpty())
                    return ProcessingResult.error(LogStatus.ERROR,
                        "The variable file [" + fileName + "] line [" + (i + 1)
                            + "] has an empty key.", Map.of());

                if (values.containsKey(key))
                    return ProcessingResult.error(LogStatus.ERROR,
                        "The variable file [" + fileName + "] sets the key ["
                            + key + "] more than once.", Map.of());

                values.put(key, line.substring(separator + 1).trim());
            }

            return ProcessingResult.success(LogStatus.INFO,
                "The variable file [" + fileName + "] parsed "
                    + values.size() + " key(s).", values);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while parsing the variable file [" + fileName + "].", e, Map.of());
        }
    }
}
