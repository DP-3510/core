package io.github.dp3510.core.interfaces.variables;
// java
import java.nio.file.Path;
import java.util.Map;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Variable-file parser SPI (universal-app-config plan — core var
 * resolution engine, step S2): one contract per supported file
 * FORMAT behind {@code config.CoreVarBootstrap}'s {@code file} source.
 * A new format is a new parser module registered into
 * {@code config.VarFileParserRegistry} — zero consumer changes.
 *
 * <p>Contract:
 * <ul>
 *   <li>{@link #formatId()} is the stable lowercase identifier the
 *       {@code --config-format=} bootstrap directive names
 *       ({@code conf}, {@code dotenv} [docker-compat alias over the
 *       same grammar], {@code json}, {@code properties},
 *       {@code txt}, …).</li>
 *   <li>{@link #parseFile(Path)} reads ONE file and returns its flat
 *       key/value pairs. The parser is ALL-OR-NOTHING per file: a
 *       malformed line, a duplicate key, invalid encoding or an
 *       unreadable file is an honest error {@link ProcessingResult}
 *       carrying an EMPTY map — never a partial apply.</li>
 *   <li>Values may carry secret material: parsers never log file
 *       contents or values, and diagnostics name the file and the
 *       offending KEY only, never the value.</li>
 * </ul>
 *
 * <p>Implementations must be stateless and thread-safe — the registry
 * hands the same instance to concurrent bootstrap/reload lanes.
 *
 * @since 2.1.0
 */
public interface LxVarFileParserInt {

    /**
     * @return the stable lowercase format identifier named by the
     *         {@code --config-format} bootstrap directive
     */
    public String formatId();

    /**
     * @param file the resolved file to parse (never {@code null})
     * @return the file's flat key/value map on success; an error
     *         {@link ProcessingResult} with an empty map on ANY
     *         failure — missing/unreadable file, malformed content,
     *         duplicate key, unsupported shape
     */
    public ProcessingResult<Map<String, String>> parseFile(
        Path file
    );
}
