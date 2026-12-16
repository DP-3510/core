package io.github.dp3510.core.interfaces.environment;
// java
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public interface LxSecretStoreInt {

    public ProcessingResult<Boolean> put(
        String key,
        char[] secret
    );

    public boolean exist(
        String key
    );

    public ProcessingResult<char[]> get(
        String key
    );

    public ProcessingResult<Boolean> remove(
        String key
    );

    public Set<String> keySet();

    public void clear();

    public void use(
        String key,
        SecretAction action
    );

    public void useAndClear(
        String key,
        SecretAction action
    );

    public interface SecretAction {

        public void execute(
            char[] secret
        );
    }
}
