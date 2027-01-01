package io.github.dp3510.core.interfaces.variables;
// java
import java.util.Collections;
import java.util.Map;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Typed variables access contract: raw {@code String} lookup plus typed
 * {@code parseX} accessors backed by {@code tools.debugging.Parse}.
 *
 * <p>Implemented by {@code VariablesModule}, an immutable snapshot of a
 * {@code Map<String, String>} (typically {@code System.getenv()}). The
 * {@code with}/{@code withAll} methods return NEW instances carrying
 * additional or overridden values — they never mutate the receiver.
 * Overridden keys are tracked so callers can tell which values came from
 * a runtime override rather than the underlying variables.
 *
 * <p>Parse methods return {@link ProcessingResult}-wrapped values: the
 * {@code (key)} overloads fail when the key is missing or empty, the
 * {@code (key, default)} overloads fall back to the default. {@code
 * parsePort} additionally validates the port range.
 *
 * @since 1.5.0
 */
public interface LxVariablesInt {

    /**
     * @param key the variable key
     * @return the raw value, or {@code null} when the key is absent or the
     *         key itself is {@code null}
     */
    public String get(
        String key
    );

    /**
     * @param key the variable key
     * @return {@code true} when the key has a non-null, non-empty value
     */
    public boolean isSet(
        String key
    );

    /**
     * @param key the variable key
     * @return the parsed string value; an error {@link ProcessingResult}
     *         when the key is unset
     */
    public ProcessingResult<String> parseString(
        String key
    );

    /**
     * @param key the variable key
     * @param defaultValue value returned when the key is unset
     * @return the parsed string value or {@code defaultValue}
     */
    public ProcessingResult<String> parseString(
        String key,
        String defaultValue
    );

    /**
     * @param key the variable key
     * @return the parsed char array (secret-safe form); an error
     *         {@link ProcessingResult} when the key is unset
     */
    public ProcessingResult<char[]> parseCharArray(
        String key
    );

    /**
     * Returns the variables value as a {@code char[]} for secret-safe
     * handling (lifecycle-hardening c-07). This narrows the WIRE
     * representation for secret consumers — the returned array can be
     * wiped after use — but it does NOT remove the JVM-inherent residual:
     * variables values fundamentally arrive as {@code String} from
     * {@code System.getenv()}/the backing map snapshot and that immutable
     * copy cannot be erased. The caller owns the returned array and
     * should wipe it after its last legitimate use.
     *
     * @param key the variable key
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
     * Secret-grade variables read (secret-zero s4). Unlike {@link
     * #getSecretCharArray} — which always converts the retained snapshot
     * {@code String} — implementations MAY source the value live instead:
     * {@code VariablesModule} overrides this to serve DECLARED secret
     * keys ({@code tools.SecretVarKeys}) through a one-shot probe that
     * produces {@code char[]} directly, creates no {@code String} for the
     * value, and retains nothing. Keys present only as runtime overrides
     * ({@code with}/{@code withAll}) still resolve through the snapshot —
     * that {@code String}-typed override is a documented, operator-initiated
     * residual.
     *
     * <p>The default implementation delegates to {@link
     * #getSecretCharArray}, so custom {@code LxVariablesInt}
     * implementations keep their existing behavior unchanged (BC-safe
     * additive method).
     *
     * <p>Ownership: the caller owns the returned array and must wipe it
     * after its last legitimate use. The JVM's own {@code
     * ProcessEnvironment} copy of process variables cannot be erased by
     * core — that is the documented floor.
     *
     * @param key the variable key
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
     * @param key the variable key
     * @return the parsed integer; an error {@link ProcessingResult} when
     *         the key is unset or not an integer
     */
    public ProcessingResult<Integer> parseInt(
        String key
    );

    /**
     * @param key the variable key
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
     * @param key the variable key
     * @return the parsed port; an error {@link ProcessingResult} when the
     *         key is unset or out of range
     */
    public ProcessingResult<Integer> parsePort(
        String key
    );

    /**
     * Like {@link #parsePort(String)} with a default for unset keys.
     *
     * @param key the variable key
     * @param defaultValue value returned when the key is unset
     * @return the parsed port or {@code defaultValue}
     */
    public ProcessingResult<Integer> parsePort(
        String key,
        int defaultValue
    );

    /**
     * @param key the variable key
     * @return the parsed long; an error {@link ProcessingResult} when the
     *         key is unset or not a long
     */
    public ProcessingResult<Long> parseLong(
        String key
    );

    /**
     * @param key the variable key
     * @param defaultValue value returned when the key is unset
     * @return the parsed long or {@code defaultValue}
     */
    public ProcessingResult<Long> parseLong(
        String key,
        long defaultValue
    );

    /**
     * @param key the variable key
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
     * @param key the variable key
     * @param defaultValue value returned when the key is unset
     * @return the parsed byte size or {@code defaultValue}
     */
    public ProcessingResult<Long> parseBytes(
        String key,
        long defaultValue
    );

    /**
     * @param key the variable key
     * @return the parsed boolean; an error {@link ProcessingResult} when
     *         the key is unset or not a boolean
     */
    public ProcessingResult<Boolean> parseBoolean(
        String key
    );

    /**
     * @param key the variable key
     * @param defaultValue value returned when the key is unset
     * @return the parsed boolean or {@code defaultValue}
     */
    public ProcessingResult<Boolean> parseBoolean(
        String key,
        boolean defaultValue
    );

    /**
     * Returns a NEW variables instance with one additional or overridden
     * value; the receiver is unchanged.
     *
     * @param key the key to set
     * @param value the value to set
     * @return a new {@link LxVariablesInt} carrying the override
     */
    public LxVariablesInt with(
        String key,
        String value
    );

    /**
     * Returns a NEW variables instance with all given overrides applied;
     * the receiver is unchanged.
     *
     * @param overrides key/value pairs to apply; {@code null} or empty
     *        returns an equivalent variables
     * @return a new {@link LxVariablesInt} carrying the overrides
     */
    public LxVariablesInt withAll(
        Map<String, String> overrides
    );

    /**
     * Returns a NEW variables instance carrying values supplied by a
     * FILE configuration layer — the app-owned {@code .conf} /
     * {@code application.properties} overlay set — rather than by a
     * runtime edit. This is the var-visibility counterpart of
     * {@link #withAll}: besides applying the values it records WHICH
     * keys are file-layer-sourced so {@code $ var}/{@code $ var-get}
     * can render an honest origin instead of lumping them into
     * {@code override}.
     *
     * <p>Precedence contract (enforced by {@code VariablesModule},
     * the production implementation): the file layer OUTRANKS
     * genuinely var-sourced (OS env) values — env is the fallback
     * source, so a file-supplied key overwrites a non-overridden
     * snapshot entry and takes the "file" origin. Keys whose current
     * value came from bootstrap ARGS ({@code fetchArgLayerKeys} —
     * {@code --KEY=VALUE} command-line pairs) are NEVER overwritten;
     * explicit invocation args keep top precedence. Keys whose
     * current value is itself an override (a previous file layer or
     * a runtime edit) ARE re-supplied, which is what makes overlay
     * reloads resubmit file values. Declared secret var keys
     * ({@code tools.SecretVarKeys}) are never injected into the
     * snapshot by a file layer.
     *
     * <p>The default implementation delegates to {@link #withAll} so
     * custom {@code LxVariablesInt} implementations keep their
     * existing behavior — the values still apply, only the origin
     * granularity is lost (documented BC-safe additive method).
     *
     * @param fileValues key/value pairs resolved from the app's own
     *        file configuration layers; {@code null} or empty returns
     *        an equivalent variables
     * @return a new {@link LxVariablesInt} carrying the file-layer
     *         values with their origin tracked
     */
    public default LxVariablesInt withFileLayer(
        Map<String, String> fileValues
    ) {
        return withAll(fileValues);
    }

    /**
     * @return a snapshot map of all variables values
     */
    public Map<String, String> asMap();

    /**
     * @param key the variable key
     * @return {@code true} when the key's value came from a runtime
     *         override ({@link #with}/{@link #withAll}) rather than the
     *         underlying variables
     */
    public boolean isOverridden(
        String key
    );

    /**
     * @return the set of keys whose values came from runtime overrides
     */
    public Set<String> fetchOverriddenKeys();

    /**
     * @return the set of keys whose CURRENT value was supplied by a
     *         file configuration layer ({@link #withFileLayer} — the
     *         app-owned {@code .conf}/{@code application.properties}
     *         overlay set) rather than by the underlying variables
     *         or a runtime edit. A key leaves this set as soon as
     *         {@link #with}/{@link #withAll} re-supplies its value —
     *         the origin always describes how the current value
     *         arrived. The default is empty so custom implementations
     *         report no file-layer keys (BC-safe additive method).
     */
    public default Set<String> fetchFileLayerKeys() {
        return Collections.emptySet();
    }

    /**
     * @return the set of keys whose CURRENT value was supplied by the
     *         bootstrap ARGUMENTS layer ({@code --KEY=VALUE} command-line
     *         pairs resolved by {@code config.CoreVarBootstrap} when the
     *         {@code args} source is active) rather than by the
     *         underlying variables, a file layer, or a runtime edit.
     *         Arg-sourced keys are boot-latched: {@link #with}/
     *         {@link #withAll}/{@code withFileLayer} re-supply clears the
     *         mark exactly like {@link #fetchFileLayerKeys}. The default
     *         is empty so custom implementations report no arg-layer
     *         keys (BC-safe additive method).
     */
    public default Set<String> fetchArgLayerKeys() {
        return Collections.emptySet();
    }

    /**
     * Returns a NEW variables instance marking the given keys as
     * FILE-LAYER-sourced — the "$ var-sync" bookkeeping call made
     * after the register values were persisted into the app file
     * layers (spec overlays and/or the built-in runtime.conf). A
     * synced key keeps its value but its origin becomes "file": it
     * leaves the runtime-edited set
     * ({@code fetchOverriddenKeys() - fetchFileLayerKeys() -
     * fetchArgLayerKeys()}) so a later "$ var-sync" does not rewrite
     * it. Keys absent from the snapshot or null/empty input are
     * ignored.
     *
     * <p>The default implementation returns {@code this} — custom
     * {@code LxVariablesInt} implementations without origin tracking
     * simply keep reporting the keys as edited (BC-safe additive
     * method; re-syncing is idempotent).
     *
     * @param syncedKeys keys whose current register values were just
     *        persisted into file layers
     * @return a new {@link LxVariablesInt} with the synced origins
     *         updated, or {@code this} when nothing changed
     */
    public default LxVariablesInt withSyncedFileKeys(
        Set<String> syncedKeys
    ) {
        return this;
    }
}
