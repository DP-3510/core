package io.github.dp3510.core.config;
// java
import java.nio.file.Path;
import java.util.Map;
// mvn
// own
import io.github.dp3510.core.interfaces.variables.LxVarFileParserInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// DotConfVarFileParser — the "conf" format adapter over the
// canonical DotConfParser (§2.5 grammar: quoting, inline comments,
// export prefix, duplicate/malformed rejection, strict UTF-8). This
// is the format the app-owned .conf overlay layers use; the
// registry entry lets --config-file=NAME.conf resolve through the
// SAME grammar everywhere. A second instance registered under the
// legacy "dotenv" format id keeps docker-preset .env flows working
// over the identical grammar (builds use .conf/conf).
public final class DotConfVarFileParser implements LxVarFileParserInt {

    private final String formatId;

    public DotConfVarFileParser() {
        this("conf");
    }

    // package-private — the registry's docker-compat "dotenv" alias
    DotConfVarFileParser(
        String formatId
    ) {
        this.formatId = formatId;
    }

    @Override
    public String formatId() {
        return formatId;
    }

    @Override
    public ProcessingResult<Map<String, String>> parseFile(
        Path file
    ) {
        return DotConfParser.parseFile(file);
    }
}
