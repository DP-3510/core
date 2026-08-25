package core.terminal.available_commands.status;
// java
import java.util.ArrayList;
import java.util.List;
// mvn
// own
import core.interfaces.LxCommandInt;
import core.main.ModuleManager;
import core.secrets.*;

public class AllSecretsStatusCommand implements LxCommandInt {
    @Override
    public void processing() {
        String rowTemplate = "%-40s [%s]\n";
        StringBuilder sb = new StringBuilder();

        sb.append("Loaded secrets:\n");
        
        SecretManager secretManager = ModuleManager.getSecretManager();
        List<String> keys = new ArrayList<>(secretManager.keySet());

        for (int i = 0; i < keys.size(); i++) {
            sb.append(String.format(rowTemplate, "", keys.get(i)));    
        }
        
        System.out.println();
        System.out.print(sb.toString());
    }    
}
