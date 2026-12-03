package io.github.dp3510.core.secrets;
// java
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
// mvn
// own

public class SecretManager {

    private final Map<String, char[]> secrets = new ConcurrentHashMap<>();

    public void put(String key, char[] secret) {
        if (key == null || secret == null) return;

        secrets.put(key, Arrays.copyOf(secret, secret.length));
    }

    public boolean exist(String key) {
        if (key == null)
            return false;

        return secrets.containsKey(key);
    }

    // Secrets stored here are process-scoped and may be used for the application lifetime.
    public char[] get(String key) {
        if (key == null)
            return new char[0];

        char[] secret = secrets.get(key);
        if (secret == null)
            return null;

        return Arrays.copyOf(secret, secret.length);
    }

    public void use(String key, SecretAction action) {
        if (key == null || action == null) return;

        char[] secret = secrets.get(key);
        if (secret == null) return;

        char[] secretCopy = Arrays.copyOf(secret, secret.length);
        try {
            action.execute(secretCopy);
        } finally {
            Arrays.fill(secretCopy, '\0');
        }
    }

    public void useAndClear(String key, SecretAction action) {
        if (key == null || action == null) return;

        char[] secret = secrets.remove(key);
        if (secret == null) return;

        char[] secretCopy = Arrays.copyOf(secret, secret.length);
        try {
            action.execute(secretCopy);
        } finally {
            Arrays.fill(secretCopy, '\0');
            Arrays.fill(secret, '\0');
        }
    }

    public void remove(String key) {
        if (key == null) return;

        char[] secret = secrets.remove(key);
        if (secret != null) {
            Arrays.fill(secret, '\0');
        }
    }

    public Set<String> keySet() {
        return new LinkedHashSet<>(secrets.keySet());
    }

    public void clear() {
        for (String key : secrets.keySet()) {
            remove(key);
        }
    }

    public interface SecretAction {
        void execute(char[] secret);
    }
}
