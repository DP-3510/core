package io.github.dp3510.core.tools;
// java
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public final class Environment {

    private final Map<String, String> values;

    public Environment(
        Map<String, String> values
    ) {
        if (values == null)
            this.values = Collections.emptyMap();
        else
            this.values = Collections.unmodifiableMap(new HashMap<>(values));
    }

    public static Environment system() {
        return new Environment(System.getenv());
    }

    public static Environment of(
        Map<String, String> values
    ) {
        return new Environment(values);
    }

    public String get(
        String key
    ) {
        if (key == null)
            return null;

        return values.get(key);
    }

    public boolean isSet(
        String key
    ) {
        String value = get(key);
        return value != null && !value.isEmpty();
    }

    public ProcessingResult<String> parseString(
        String key
    ) {
        return Parse.toString(key, get(key));
    }

    public ProcessingResult<String> parseString(
        String key,
        String defaultValue
    ) {
        return Parse.toString(key, get(key), defaultValue);
    }

    public ProcessingResult<char[]> parseCharArray(
        String key
    ) {
        return Parse.toCharArray(key, get(key));
    }

    public ProcessingResult<Integer> parseInt(
        String key
    ) {
        return Parse.toInt(key, get(key));
    }

    public ProcessingResult<Integer> parseInt(
        String key,
        int defaultValue
    ) {
        return Parse.toInt(key, get(key), defaultValue);
    }

    public ProcessingResult<Integer> parsePort(
        String key
    ) {
        return Parse.toPort(key, get(key));
    }

    public ProcessingResult<Integer> parsePort(
        String key,
        int defaultValue
    ) {
        return Parse.toPort(key, get(key), defaultValue);
    }

    public ProcessingResult<Long> parseLong(
        String key
    ) {
        return Parse.toLong(key, get(key));
    }

    public ProcessingResult<Long> parseLong(
        String key,
        long defaultValue
    ) {
        return Parse.toLong(key, get(key), defaultValue);
    }

    public ProcessingResult<Boolean> parseBoolean(
        String key
    ) {
        return Parse.toBoolean(key, get(key));
    }

    public ProcessingResult<Boolean> parseBoolean(
        String key,
        boolean defaultValue
    ) {
        return Parse.toBoolean(key, get(key), defaultValue);
    }

    public Environment with(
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

        return new Environment(copy);
    }

    public Environment withAll(
        Map<String, String> overrides
    ) {
        if (overrides == null || overrides.isEmpty())
            return this;

        HashMap<String, String> copy = new HashMap<>(values);
        copy.putAll(overrides);
        return new Environment(copy);
    }

    public Map<String, String> asMap() {
        return values;
    }
}
