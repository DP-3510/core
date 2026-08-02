package core.secrets;
// java
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
// mvn
// own

public class SecretManager {

    private volatile Map<String, char[]> secrets = new HashMap<>();
    
    public void put(String key, char[] secret) {
        if (key == null || secret == null) return;

        secrets.put(key, secret);
    }

    public boolean exist(String key) {
        if (key == null)
            return false;

        return secrets.containsKey(key);
    }

    // only static type secrets that are used to be used in continiue of application live
    public char[] get(String key) {
        if (key == null)
            return new char['0'];
        
        return secrets.get(key);
    }

    public void use(String key, SecretAction action) {
        if (key == null || action == null) return;

        char[] secret = secrets.get(key);
        if (secret == null) return;

        action.execute(secret);        
    }

    public void useAndClear(String key, SecretAction action) {
        if (key == null || action == null) return;

        char[] secret = secrets.get(key);
        if (secret == null) return;

        try {
            action.execute(secret);
        } finally {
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
        return secrets.keySet();
    }

    public void clear() {
        for (char[] secret : secrets.values()) {
            if (secret != null) {
                Arrays.fill(secret, '\0');
            }
        }
        secrets.clear();
    }

    public interface SecretAction {
        void execute(char[] secret);
    }
}