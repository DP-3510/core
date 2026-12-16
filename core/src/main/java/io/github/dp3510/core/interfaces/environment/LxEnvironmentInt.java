package io.github.dp3510.core.interfaces.environment;
// java
import java.util.Map;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public interface LxEnvironmentInt {

    public String get(
        String key
    );

    public boolean isSet(
        String key
    );

    public ProcessingResult<String> parseString(
        String key
    );

    public ProcessingResult<String> parseString(
        String key,
        String defaultValue
    );

    public ProcessingResult<char[]> parseCharArray(
        String key
    );

    public ProcessingResult<Integer> parseInt(
        String key
    );

    public ProcessingResult<Integer> parseInt(
        String key,
        int defaultValue
    );

    public ProcessingResult<Integer> parsePort(
        String key
    );

    public ProcessingResult<Integer> parsePort(
        String key,
        int defaultValue
    );

    public ProcessingResult<Long> parseLong(
        String key
    );

    public ProcessingResult<Long> parseLong(
        String key,
        long defaultValue
    );

    public ProcessingResult<Boolean> parseBoolean(
        String key
    );

    public ProcessingResult<Boolean> parseBoolean(
        String key,
        boolean defaultValue
    );

    public LxEnvironmentInt with(
        String key,
        String value
    );

    public LxEnvironmentInt withAll(
        Map<String, String> overrides
    );

    public Map<String, String> asMap();

    public boolean isOverridden(
        String key
    );

    public Set<String> fetchOverriddenKeys();
}
