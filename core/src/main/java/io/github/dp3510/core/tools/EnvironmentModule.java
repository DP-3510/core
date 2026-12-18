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
 * <p>Construct via {@link #system()} (wraps {@code System.getenv()}) or
 * {@link #of(Map)} (custom values, e.g. tests). All reads are
 * null-safe; {@code with}/{@code withAll} return new instances and track
 * overridden keys.
 *
 * @since 2.0.0-beta
 */
public final class EnvironmentModule implements LxEnvironmentInt {

    private final Map<String, String> values;
    private final Set<String> overriddenKeys;

    public EnvironmentModule(
        Map<String, String> values
    ) {
        this(values, Collections.emptySet());
    }

    private EnvironmentModule(
        Map<String, String> values,
        Set<String> overriddenKeys
    ) {
        if (values == null)
            this.values = Collections.emptyMap();
        else
            this.values = Collections.unmodifiableMap(new HashMap<>(values));

        if (overriddenKeys == null || overriddenKeys.isEmpty())
            this.overriddenKeys = Collections.emptySet();
        else
            this.overriddenKeys = Collections.unmodifiableSet(new HashSet<>(overriddenKeys));
    }

    public static EnvironmentModule system() {
        return new EnvironmentModule(System.getenv());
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

        return new EnvironmentModule(copy, newOverriddenKeys);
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

        return new EnvironmentModule(copy, newOverriddenKeys);
    }

    @Override
    public Map<String, String> asMap() {
        return values;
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
