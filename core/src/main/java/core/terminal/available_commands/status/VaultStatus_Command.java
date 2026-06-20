package core.terminal.available_commands.status;
// java
// spring
// own
import core.interfaces.Command_Int;
import core.configs.Vault_Configurations;

public class VaultStatus_Command implements Command_Int {
    @Override
    public void processing() {
        String rowTemplate = "%-40s [%s]\n";
        StringBuilder sb = new StringBuilder();

        if (!Vault_Configurations.WERE_LOADED) {
            sb.append("Vault configurations weren`t load yet.\n");
        }
        else {
            sb.append("Vault configurations:\n");
            
            sb.append(String.format(rowTemplate, "VAULT_USE:", Vault_Configurations.VAULT_USE));
            sb.append(String.format(rowTemplate, "VAULT_TLS_VERSION:", Vault_Configurations.VAULT_TLS_VERSION));
            sb.append("\n");

            sb.append(String.format(rowTemplate, "VAULT_PROTOCOL:", Vault_Configurations.VAULT_PROTOCOL));            
            sb.append(String.format(rowTemplate, "VAULT_HOST:", Vault_Configurations.VAULT_HOST));
            sb.append(String.format(rowTemplate, "VAULT_PORT:", Vault_Configurations.VAULT_PORT));
            sb.append(String.format(rowTemplate, "VAULT_ADDR:", Vault_Configurations.VAULT_ADDR));
        }
        System.out.println();
        System.out.print(sb.toString());
    }
}
