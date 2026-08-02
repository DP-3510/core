package core.terminal.available_commands.status;
// java
// mvn
// own
import core.interfaces.LxCommandInt;
import core.main.ModuleManager;
import core.configs.VaultConfigurations;

public class VaultStatusCommand implements LxCommandInt {
    @Override
    public void processing() {
        String rowTemplate = "%-40s [%s]\n";
        StringBuilder sb = new StringBuilder();

        VaultConfigurations vaultConfigurations = ModuleManager.getVaultConfigurations();
        
        if (vaultConfigurations == null) {
            sb.append("Vault configurations module wasn`t build yet.\n");
        }
        else {
            sb.append("Vault configurations:\n");
            
            sb.append(String.format(rowTemplate, "VAULT_USE:", vaultConfigurations.VAULT_USE));
            sb.append("\n");

            sb.append(String.format(rowTemplate, "VAULT_PROTOCOL:", vaultConfigurations.VAULT_PROTOCOL));            
            sb.append(String.format(rowTemplate, "VAULT_HOST:", vaultConfigurations.VAULT_HOST));
            sb.append(String.format(rowTemplate, "VAULT_PORT:", vaultConfigurations.VAULT_PORT));
            sb.append(String.format(rowTemplate, "VAULT_ADDR:", vaultConfigurations.VAULT_ADDR));
        }
        System.out.println();
        System.out.print(sb.toString());
    }
}
