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
// own
import io.github.dp3510.core.interfaces.variables.LxVarFileParserInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// TxtVarFileParser — the "txt" format: the deliberately dumb flat
// KEY=VALUE line format for ad-hoc variable files. Grammar (a strict
// SUBSET of conf — no quoting, no export prefix, no inline
// comments):
//
//   blank lines / '#' comments   ignored
//   KEY=VALUE                    KEY = [A-Za-z_][A-Za-z0-9_]*,
//                                whitespace around '=' trimmed;
//                                the value is the literal remainder,
//                                trimmed — '#' is NOT special inside
//                                a value
//   duplicate key in file        ERROR -> whole file rejected
//   malformed line               ERROR -> whole file rejected
//   BOM / CRLF / non-UTF8        BOM stripped; \r\n and \n accepted;
//                                invalid UTF-8 rejects the file
//
// All-or-nothing per file, same discipline as DotConfParser. Values
// may carry secret material — never logged.
public final class TxtVarFileParser implements LxVarFileParserInt {

    // CONSTANTS
    private static final Pattern KEY_PATTERN =
        Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    @Override
    public String formatId() {
        return "txt";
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
                if (line.isEmpty() || line.startsWith("#"))
                    continue;

                int equals = line.indexOf('=');
                if (equals < 0)
                    return ProcessingResult.error(LogStatus.ERROR,
                        "The variable file [" + fileName + "] line [" + (i + 1)
                            + "] is malformed: expected KEY=VALUE.", Map.of());

                String key = line.substring(0, equals).trim();
                if (!KEY_PATTERN.matcher(key).matches())
                    return ProcessingResult.error(LogStatus.ERROR,
                        "The variable file [" + fileName + "] line [" + (i + 1)
                            + "] has an invalid key [" + key
                            + "] — expected [A-Za-z_][A-Za-z0-9_]*.", Map.of());

                if (values.containsKey(key))
                    return ProcessingResult.error(LogStatus.ERROR,
                        "The variable file [" + fileName + "] sets the key ["
                            + key + "] more than once.", Map.of());

                values.put(key, line.substring(equals + 1).trim());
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
