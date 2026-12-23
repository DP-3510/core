package io.github.dp3510.core.tools;
// java
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Immutable {@link LxEnvironmentInt} implementation backed by an
 * unmodifiable copy of a {@code Map<String, String>} — the canonical
 * environment snapshot used across the codebase.
 *
 * <p>Construct via {@link #system()} (wraps {@code System.getenv()} minus
 * the {@link SecretEnvKeys#DECLARED_SECRET_ENV_KEYS} exclusion set) or
 * {@link #of(Map)} (custom values, e.g. tests — trusted verbatim, no
 * exclusions). All reads are null-safe; {@code with}/{@code withAll}
 * return new instances and track overridden keys.
 *
 * <p><b>Behavior change (secret-zero s4, deliberate):</b> snapshots built
 * by {@link #system()} OMIT declared secret env keys entirely — {@code
 * get}/{@code isSet}/{@code parseX}/{@code asMap} treat them as absent so
 * core retains no second {@code String} copy of secret values. Secret
 * consumers must use {@link #readSecretCharArray}, which resolves them
 * live through {@link SecretEnvProbe}. Runtime overrides of declared
 * secret keys via {@code with}/{@code withAll} are still stored verbatim
 * ({@code String}-typed by contract — a documented, operator-initiated
 * residual) and take precedence over the live probe.
 *
 * @since 2.0.0-beta
 */
public final class EnvironmentModule implements LxEnvironmentInt {

    private final Map<String, String> values;
    private final Set<String> overriddenKeys;
    private final Set<String> excludedSecretKeys;

    public EnvironmentModule(
        Map<String, String> values
    ) {
        this(values, Collections.emptySet(), Collections.emptySet());
    }

    private EnvironmentModule(
        Map<String, String> values,
        Set<String> overriddenKeys,
        Set<String> excludedSecretKeys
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
    }

    public static EnvironmentModule system() {
        return system(System.getenv(), SecretEnvKeys.DECLARED_SECRET_ENV_KEYS);
    }

    // package-private seam for tests and custom exclusion sets: builds
    // the snapshot from source MINUS excludedKeys. Excluded values are
    // filtered DURING the copy so the new map never references their
    // Strings (System.getenv()'s own map still holds them — the JVM
    // floor documented in secret-lifecycle.md).
    static EnvironmentModule system(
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

        return new EnvironmentModule(snapshot, Collections.emptySet(), exclusions);
    }

    public static EnvironmentModule of(
        Map<String, String> values
    ) {
        return new EnvironmentModule(values);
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
    public EnvironmentModule with(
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

        // the exclusion set is preserved so a derived environment never
        // resurrects excluded secret keys into the snapshot
        return new EnvironmentModule(copy, newOverriddenKeys, excludedSecretKeys);
    }

    @Override
    public EnvironmentModule withAll(
        Map<String, String> overrides
    ) {
        if (overrides == null || overrides.isEmpty())
            return this;

        HashMap<String, String> copy = new HashMap<>(values);
        copy.putAll(overrides);

        Set<String> newOverriddenKeys = new HashSet<>(overriddenKeys);
        newOverriddenKeys.addAll(overrides.keySet());

        return new EnvironmentModule(copy, newOverriddenKeys, excludedSecretKeys);
    }

    @Override
    public Map<String, String> asMap() {
        return values;
    }

    // secret-zero s4: secret-grade read. Resolution order:
    //   1. runtime override — with()/withAll() values are String-typed
    //      (BC-forced on LxEnvironmentInt.with) and are an explicit,
    //      operator-initiated residual; they win so env-edit keeps working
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
            return SecretEnvProbe.fetchCharArray(key);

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
}
