package io.github.dp3510.core.tools;
// java
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Immutable {@link LxVariablesInt} implementation backed by an
 * unmodifiable copy of a {@code Map<String, String>} — the canonical
 * variables snapshot used across the codebase.
 *
 * <p>Construct via {@link #system()} (wraps {@code System.getenv()} minus
 * the {@link SecretVarKeys#DECLARED_SECRET_VAR_KEYS} exclusion set) or
 * {@link #of(Map)} (custom values, e.g. tests — trusted verbatim, no
 * exclusions). All reads are null-safe; {@code with}/{@code withAll}
 * return new instances and track overridden keys.
 *
 * <p><b>Behavior change (secret-zero s4, deliberate):</b> snapshots built
 * by {@link #system()} OMIT declared secret var keys entirely — {@code
 * get}/{@code isSet}/{@code parseX}/{@code asMap} treat them as absent so
 * core retains no second {@code String} copy of secret values. Secret
 * consumers must use {@link #readSecretCharArray}, which resolves them
 * live through {@link SecretVarProbe}. Runtime overrides of declared
 * secret keys via {@code with}/{@code withAll} are still stored verbatim
 * ({@code String}-typed by contract — a documented, operator-initiated
 * residual) and take precedence over the live probe.
 *
 * @since 2.0.0-beta
 */
public final class VariablesModule implements LxVariablesInt {

    private final Map<String, String> values;
    private final Set<String> overriddenKeys;
    private final Set<String> excludedSecretKeys;
    private final Set<String> fileLayerKeys;
    private final Set<String> argLayerKeys;

    public VariablesModule(
        Map<String, String> values
    ) {
        this(values, Collections.emptySet(), Collections.emptySet(), Collections.emptySet(), Collections.emptySet());
    }

    private VariablesModule(
        Map<String, String> values,
        Set<String> overriddenKeys,
        Set<String> excludedSecretKeys,
        Set<String> fileLayerKeys,
        Set<String> argLayerKeys
    ) {
        if (values == null)
            this.values = Collections.emptyMap();
        else
            this.values = Collections.unmodifiableMap(new HashMap<>(values));

        if (overriddenKeys == null || overriddenKeys.isEmpty())
            this.overriddenKeys = Collections.emptySet();
        else
            this.overriddenKeys = Collections.unmodifiableSet(new HashSet<>(overriddenKeys));

        if (excludedSecretKeys == null || excludedSecretKeys.isEmpty())
            this.excludedSecretKeys = Collections.emptySet();
        else
            this.excludedSecretKeys = Collections.unmodifiableSet(new HashSet<>(excludedSecretKeys));

        if (fileLayerKeys == null || fileLayerKeys.isEmpty())
            this.fileLayerKeys = Collections.emptySet();
        else
            this.fileLayerKeys = Collections.unmodifiableSet(new HashSet<>(fileLayerKeys));

        if (argLayerKeys == null || argLayerKeys.isEmpty())
            this.argLayerKeys = Collections.emptySet();
        else
            this.argLayerKeys = Collections.unmodifiableSet(new HashSet<>(argLayerKeys));
    }

    public static VariablesModule system() {
        return system(System.getenv(), SecretVarKeys.DECLARED_SECRET_VAR_KEYS);
    }

    // package-private seam for tests and custom exclusion sets: builds
    // the snapshot from source MINUS excludedKeys. Excluded values are
    // filtered DURING the copy so the new map never references their
    // Strings (System.getenv()'s own map still holds them — the JVM
    // floor documented in secret-lifecycle.md).
    static VariablesModule system(
        Map<String, String> source,
        Set<String> excludedKeys
    ) {
        Set<String> exclusions = excludedKeys == null
            ? Collections.emptySet()
            : excludedKeys;

        HashMap<String, String> snapshot = new HashMap<>();
        if (source != null) {
            for (Map.Entry<String, String> entry : source.entrySet()) {
                if (exclusions.contains(entry.getKey()))
                    continue;

                snapshot.put(entry.getKey(), entry.getValue());
            }
        }

        return new VariablesModule(snapshot, Collections.emptySet(), exclusions, Collections.emptySet(), Collections.emptySet());
    }

    // RESOLVED — the bootstrap seam behind config.CoreVarBootstrap:
    // builds the unified var store from ALREADY-merged source maps.
    //   values          the effective key/value snapshot (precedence
    //                   already applied by the caller)
    //   overriddenKeys  keys whose value did NOT come from the process
    //                   variables — file- and arg-layer winners; real
    //                   OS-var winners stay non-overridden so $ var
    //                   reports them "system" (env is the fallback
    //                   layer — file layers may still override them
    //                   later via withFileLayer)
    //   fileLayerKeys   subset of overriddenKeys supplied by file
    //                   configuration layers (rendered "file")
    //   argLayerKeys    subset supplied by bootstrap --KEY=VALUE args
    //                   (rendered "arg")
    // Declared secret var keys are ALWAYS excluded from the snapshot
    // (secret-zero s4) — the caller must not inject them; file-layer
    // secret values are dropped by the bootstrap before this call.
    public static VariablesModule resolved(
        Map<String, String> values,
        Set<String> overriddenKeys,
        Set<String> fileLayerKeys,
        Set<String> argLayerKeys
    ) {
        return new VariablesModule(values, overriddenKeys,
            SecretVarKeys.DECLARED_SECRET_VAR_KEYS, fileLayerKeys, argLayerKeys);
    }

    public static VariablesModule of(
        Map<String, String> values
    ) {
        return new VariablesModule(values);
    }

    @Override
    public String get(
        String key
    ) {
        if (key == null)
            return null;

        return values.get(key);
    }

    @Override
    public boolean isSet(
        String key
    ) {
        String value = get(key);
        return value != null && !value.isEmpty();
    }

    @Override
    public ProcessingResult<String> parseString(
        String key
    ) {
        return Parse.toString(key, get(key));
    }

    @Override
    public ProcessingResult<String> parseString(
        String key,
        String defaultValue
    ) {
        return Parse.toString(key, get(key), defaultValue);
    }

    @Override
    public ProcessingResult<char[]> parseCharArray(
        String key
    ) {
        return Parse.toCharArray(key, get(key));
    }

    @Override
    public ProcessingResult<Integer> parseInt(
        String key
    ) {
        return Parse.toInt(key, get(key));
    }

    @Override
    public ProcessingResult<Integer> parseInt(
        String key,
        int defaultValue
    ) {
        return Parse.toInt(key, get(key), defaultValue);
    }

    @Override
    public ProcessingResult<Integer> parsePort(
        String key
    ) {
        return Parse.toPort(key, get(key));
    }

    @Override
    public ProcessingResult<Integer> parsePort(
        String key,
        int defaultValue
    ) {
        return Parse.toPort(key, get(key), defaultValue);
    }

    @Override
    public ProcessingResult<Long> parseLong(
        String key
    ) {
        return Parse.toLong(key, get(key));
    }

    @Override
    public ProcessingResult<Long> parseLong(
        String key,
        long defaultValue
    ) {
        return Parse.toLong(key, get(key), defaultValue);
    }

    @Override
    public ProcessingResult<Long> parseBytes(
        String key
    ) {
        return Parse.toBytes(key, get(key));
    }

    @Override
    public ProcessingResult<Long> parseBytes(
        String key,
        long defaultValue
    ) {
        return Parse.toBytes(key, get(key), defaultValue);
    }

    @Override
    public ProcessingResult<Boolean> parseBoolean(
        String key
    ) {
        return Parse.toBoolean(key, get(key));
    }

    @Override
    public ProcessingResult<Boolean> parseBoolean(
        String key,
        boolean defaultValue
    ) {
        return Parse.toBoolean(key, get(key), defaultValue);
    }

    @Override
    public VariablesModule with(
        String key,
        String value
    ) {
        if (key == null)
            return this;

        HashMap<String, String> copy = new HashMap<>(values);
        if (value == null)
            copy.remove(key);
        else
            copy.put(key, value);

        Set<String> newOverriddenKeys = new HashSet<>(overriddenKeys);
        newOverriddenKeys.add(key);

        // a with() edit re-supplies the value outside the file layers —
        // the key's origin becomes a plain runtime override ("edited"),
        // so $ var/$ var-get stop reporting it as file- or arg-sourced
        Set<String> newFileLayerKeys = new HashSet<>(fileLayerKeys);
        newFileLayerKeys.remove(key);
        Set<String> newArgLayerKeys = new HashSet<>(argLayerKeys);
        newArgLayerKeys.remove(key);

        // the exclusion set is preserved so a derived variables never
        // resurrects excluded secret keys into the snapshot
        return new VariablesModule(copy, newOverriddenKeys, excludedSecretKeys, newFileLayerKeys, newArgLayerKeys);
    }

    @Override
    public VariablesModule withAll(
        Map<String, String> overrides
    ) {
        if (overrides == null || overrides.isEmpty())
            return this;

        HashMap<String, String> copy = new HashMap<>(values);
        copy.putAll(overrides);

        Set<String> newOverriddenKeys = new HashSet<>(overriddenKeys);
        newOverriddenKeys.addAll(overrides.keySet());

        // generic overrides re-supply values outside the file layers —
        // touched keys lose their file-layer and arg-layer origins
        // (untouched keys keep them)
        Set<String> newFileLayerKeys = new HashSet<>(fileLayerKeys);
        newFileLayerKeys.removeAll(overrides.keySet());
        Set<String> newArgLayerKeys = new HashSet<>(argLayerKeys);
        newArgLayerKeys.removeAll(overrides.keySet());

        return new VariablesModule(copy, newOverriddenKeys, excludedSecretKeys, newFileLayerKeys, newArgLayerKeys);
    }

    // var-layer visibility: file configuration layers (.conf /
    // application.properties overlay sets owned by the app) supply
    // values through this verb so $ var/$ var-get can report an honest
    // "file" origin instead of a generic "override". Semantics:
    //   - the file layer OUTRANKS genuinely var-sourced (OS env)
    //     values — env is the fallback layer, so a file-supplied key
    //     overwrites a non-overridden snapshot entry and takes the
    //     "file" origin
    //   - a key whose current value came from bootstrap ARGS
    //     (--KEY=VALUE, arg-layer origin) is NEVER overwritten —
    //     explicit invocation args keep top precedence
    //   - a key whose current value is an override (previous file
    //     layer or runtime edit) IS re-supplied and re-marked — this
    //     is what makes overlay reloads resubmit file values
    //   - declared secret var keys are never injected into the
    //     snapshot by a file layer (secret-zero s4 invariant)
    //   - applied keys are marked overridden AND file-layer-sourced
    @Override
    public VariablesModule withFileLayer(
        Map<String, String> fileValues
    ) {
        if (fileValues == null || fileValues.isEmpty())
            return this;

        HashMap<String, String> copy = new HashMap<>(values);
        Set<String> newOverriddenKeys = new HashSet<>(overriddenKeys);
        Set<String> newFileLayerKeys = new HashSet<>(fileLayerKeys);
        Set<String> newArgLayerKeys = new HashSet<>(argLayerKeys);
        boolean changed = false;

        for (Map.Entry<String, String> entry : fileValues.entrySet()) {
            String key = entry.getKey();
            if (key == null)
                continue;

            // arg-layer guard: bootstrap --KEY=VALUE args are the
            // top-precedence source — a file layer never overwrites
            // an arg-sourced value and the key keeps its "arg" origin
            if (argLayerKeys.contains(key))
                continue;

            // declared secret keys stay out of the snapshot — a file
            // layer must not smuggle secret-grade values into the
            // String-typed map (secret-zero s4)
            if (excludedSecretKeys.contains(key))
                continue;

            copy.put(key, entry.getValue());
            newOverriddenKeys.add(key);
            newFileLayerKeys.add(key);
            // a file-layer re-supply supersedes any arg-layer origin —
            // the key's current value now arrived from a file
            newArgLayerKeys.remove(key);
            changed = true;
        }

        if (!changed)
            return this;

        return new VariablesModule(copy, newOverriddenKeys, excludedSecretKeys, newFileLayerKeys, newArgLayerKeys);
    }

    // "$ var-sync" bookkeeping — keys just persisted into file layers
    // take the "file" origin: they stay overridden (file-layer keys
    // are an overridden subset) and LEAVE the arg layer, so the
    // runtime-edited set (overridden - file - arg) no longer reports
    // them. Only keys present in the snapshot are marked.
    @Override
    public VariablesModule withSyncedFileKeys(
        Set<String> syncedKeys
    ) {
        if (syncedKeys == null || syncedKeys.isEmpty())
            return this;

        Set<String> present = new HashSet<>(values.keySet());
        present.retainAll(syncedKeys);
        if (present.isEmpty())
            return this;

        Set<String> newOverriddenKeys = new HashSet<>(overriddenKeys);
        newOverriddenKeys.addAll(present);

        Set<String> newFileLayerKeys = new HashSet<>(fileLayerKeys);
        newFileLayerKeys.addAll(present);

        Set<String> newArgLayerKeys = new HashSet<>(argLayerKeys);
        newArgLayerKeys.removeAll(present);

        return new VariablesModule(values, newOverriddenKeys, excludedSecretKeys, newFileLayerKeys, newArgLayerKeys);
    }

    @Override
    public Map<String, String> asMap() {
        return values;
    }

    // secret-zero s4: secret-grade read. Resolution order:
    //   1. runtime override — with()/withAll() values are String-typed
    //      (BC-forced on LxVariablesInt.with) and are an explicit,
    //      operator-initiated residual; they win so var-set keeps working
    //   2. excluded secret key — live one-shot probe producing char[]
    //      with NO String for the value and nothing retained
    //   3. normal snapshot read
    @Override
    public ProcessingResult<char[]> readSecretCharArray(
        String key
    ) {
        if (key != null && overriddenKeys.contains(key))
            return getSecretCharArray(key);

        if (key != null && excludedSecretKeys.contains(key))
            return SecretVarProbe.fetchCharArray(key);

        return getSecretCharArray(key);
    }

    @Override
    public boolean isOverridden(
        String key
    ) {
        if (key == null)
            return false;

        return overriddenKeys.contains(key);
    }

    @Override
    public Set<String> fetchOverriddenKeys() {
        return Collections.unmodifiableSet(new HashSet<>(overriddenKeys));
    }

    @Override
    public Set<String> fetchFileLayerKeys() {
        return Collections.unmodifiableSet(new HashSet<>(fileLayerKeys));
    }

    @Override
    public Set<String> fetchArgLayerKeys() {
        return Collections.unmodifiableSet(new HashSet<>(argLayerKeys));
    }
}
