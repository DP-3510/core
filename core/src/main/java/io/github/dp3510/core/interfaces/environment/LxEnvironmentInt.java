package io.github.dp3510.core.interfaces.environment;
// java
import java.util.Map;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Typed environment access contract: raw {@code String} lookup plus typed
 * {@code parseX} accessors backed by {@code tools.debugging.Parse}.
 *
 * <p>Implemented by {@code EnvironmentModule}, an immutable snapshot of a
 * {@code Map<String, String>} (typically {@code System.getenv()}). The
 * {@code with}/{@code withAll} methods return NEW instances carrying
 * additional or overridden values — they never mutate the receiver.
 * Overridden keys are tracked so callers can tell which values came from
 * a runtime override rather than the underlying environment.
 *
 * <p>Parse methods return {@link ProcessingResult}-wrapped values: the
 * {@code (key)} overloads fail when the key is missing or empty, the
 * {@code (key, default)} overloads fall back to the default. {@code
 * parsePort} additionally validates the port range.
 *
 * @since 1.5.0
 */
public interface LxEnvironmentInt {

    /**
     * @param key the environment key
     * @return the raw value, or {@code null} when the key is absent or the
     *         key itself is {@code null}
     */
    public String get(
        String key
    );

    /**
     * @param key the environment key
     * @return {@code true} when the key has a non-null, non-empty value
     */
    public boolean isSet(
        String key
    );

    /**
     * @param key the environment key
     * @return the parsed string value; an error {@link ProcessingResult}
     *         when the key is unset
     */
    public ProcessingResult<String> parseString(
        String key
    );

    /**
     * @param key the environment key
     * @param defaultValue value returned when the key is unset
     * @return the parsed string value or {@code defaultValue}
     */
    public ProcessingResult<String> parseString(
        String key,
        String defaultValue
    );

    /**
     * @param key the environment key
     * @return the parsed char array (secret-safe form); an error
     *         {@link ProcessingResult} when the key is unset
     */
    public ProcessingResult<char[]> parseCharArray(
        String key
    );

    /**
     * Returns the environment value as a {@code char[]} for secret-safe
     * handling (lifecycle-hardening c-07). This narrows the WIRE
     * representation for secret consumers — the returned array can be
     * wiped after use — but it does NOT remove the JVM-inherent residual:
     * environment values fundamentally arrive as {@code String} from
     * {@code System.getenv()}/the backing map snapshot and that immutable
     * copy cannot be erased. The caller owns the returned array and
     * should wipe it after its last legitimate use.
     *
     * @param key the environment key
     * @return the value as a char array; an error {@link ProcessingResult}
     *         when the key is unset or empty
     * @see io.github.dp3510.core.tools.Parse#toCharArray(String, String)
     */
    public default ProcessingResult<char[]> getSecretCharArray(
        String key
    ) {
        String value = get(key);
        if (value == null || value.isEmpty())
            return ProcessingResult.error(ProcessingResult.LogStatus.ERROR, "Variable [" + key + "] is null or empty; expected type is [char[]].");

        return ProcessingResult.success(ProcessingResult.LogStatus.INFO, "Variable [" + key + "] was parsed successfully.", value.toCharArray());
    }

    /**
     * Secret-grade environment read (secret-zero s4). Unlike {@link
     * #getSecretCharArray} — which always converts the retained snapshot
     * {@code String} — implementations MAY source the value live instead:
     * {@code EnvironmentModule} overrides this to serve DECLARED secret
     * keys ({@code tools.SecretEnvKeys}) through a one-shot probe that
     * produces {@code char[]} directly, creates no {@code String} for the
     * value, and retains nothing. Keys present only as runtime overrides
     * ({@code with}/{@code withAll}) still resolve through the snapshot —
     * that {@code String}-typed override is a documented, operator-initiated
     * residual.
     *
     * <p>The default implementation delegates to {@link
     * #getSecretCharArray}, so custom {@code LxEnvironmentInt}
     * implementations keep their existing behavior unchanged (BC-safe
     * additive method).
     *
     * <p>Ownership: the caller owns the returned array and must wipe it
     * after its last legitimate use. The JVM's own {@code
     * ProcessEnvironment} copy of process env vars cannot be erased by
     * core — that is the documented floor.
     *
     * @param key the environment key
     * @return the value as a caller-owned char array; an error
     *         {@link ProcessingResult} when the key is unset, empty, or
     *         the live source is unavailable
     */
    public default ProcessingResult<char[]> readSecretCharArray(
        String key
    ) {
        return getSecretCharArray(key);
    }

    /**
     * @param key the environment key
     * @return the parsed integer; an error {@link ProcessingResult} when
     *         the key is unset or not an integer
     */
    public ProcessingResult<Integer> parseInt(
        String key
    );

    /**
     * @param key the environment key
     * @param defaultValue value returned when the key is unset
     * @return the parsed integer or {@code defaultValue}
     */
    public ProcessingResult<Integer> parseInt(
        String key,
        int defaultValue
    );

    /**
     * Like {@link #parseInt(String)} but additionally validates the
     * value is a valid TCP/UDP port.
     *
     * @param key the environment key
     * @return the parsed port; an error {@link ProcessingResult} when the
     *         key is unset or out of range
     */
    public ProcessingResult<Integer> parsePort(
        String key
    );

    /**
     * Like {@link #parsePort(String)} with a default for unset keys.
     *
     * @param key the environment key
     * @param defaultValue value returned when the key is unset
     * @return the parsed port or {@code defaultValue}
     */
    public ProcessingResult<Integer> parsePort(
        String key,
        int defaultValue
    );

    /**
     * @param key the environment key
     * @return the parsed long; an error {@link ProcessingResult} when the
     *         key is unset or not a long
     */
    public ProcessingResult<Long> parseLong(
        String key
    );

    /**
     * @param key the environment key
     * @param defaultValue value returned when the key is unset
     * @return the parsed long or {@code defaultValue}
     */
    public ProcessingResult<Long> parseLong(
        String key,
        long defaultValue
    );

    /**
     * @param key the environment key
     * @return the parsed byte size — a plain integer is bytes, an optional
     *         case-insensitive {@code KB}/{@code MB}/{@code GB} suffix
     *         applies a decimal (1000-based) multiplier and a decimal
     *         mantissa is allowed; an error {@link ProcessingResult} when
     *         the key is unset or not a valid byte size
     */
    public ProcessingResult<Long> parseBytes(
        String key
    );

    /**
     * @param key the environment key
     * @param defaultValue value returned when the key is unset
     * @return the parsed byte size or {@code defaultValue}
     */
    public ProcessingResult<Long> parseBytes(
        String key,
        long defaultValue
    );

    /**
     * @param key the environment key
     * @return the parsed boolean; an error {@link ProcessingResult} when
     *         the key is unset or not a boolean
     */
    public ProcessingResult<Boolean> parseBoolean(
        String key
    );

    /**
     * @param key the environment key
     * @param defaultValue value returned when the key is unset
     * @return the parsed boolean or {@code defaultValue}
     */
    public ProcessingResult<Boolean> parseBoolean(
        String key,
        boolean defaultValue
    );

    /**
     * Returns a NEW environment instance with one additional or overridden
     * value; the receiver is unchanged.
     *
     * @param key the key to set
     * @param value the value to set
     * @return a new {@link LxEnvironmentInt} carrying the override
     */
    public LxEnvironmentInt with(
        String key,
        String value
    );

    /**
     * Returns a NEW environment instance with all given overrides applied;
     * the receiver is unchanged.
     *
     * @param overrides key/value pairs to apply; {@code null} or empty
     *        returns an equivalent environment
     * @return a new {@link LxEnvironmentInt} carrying the overrides
     */
    public LxEnvironmentInt withAll(
        Map<String, String> overrides
    );

    /**
     * @return a snapshot map of all environment values
     */
    public Map<String, String> asMap();

    /**
     * @param key the environment key
     * @return {@code true} when the key's value came from a runtime
     *         override ({@link #with}/{@link #withAll}) rather than the
     *         underlying environment
     */
    public boolean isOverridden(
        String key
    );

    /**
     * @return the set of keys whose values came from runtime overrides
     */
    public Set<String> fetchOverriddenKeys();
}
