package io.github.dp3510.core.tools;
// java
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
// mvn
// own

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
