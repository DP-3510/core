package core.terminal.available_commands.status;
// own
import core.interfaces.Command_Int;
import core.secrets.env.Vault_Secrets;
import core.secrets.not_env.*;

public class AllSecretsStatus_Command implements Command_Int {
    @Override
    public void processing() {
        String rowTemplate = "%-40s [%s]\n";
        StringBuilder sb = new StringBuilder();

        if (!Vault_Secrets.getNTW_SECRETS_ARE_SET() && !Vault_Secrets.getINFR_SECRETS_ARE_SET()) {
            sb.append("Vault secrets weren`t load yet.\n");
        }
        else {
            sb.append("Vault secrets:\n");
            
            sb.append(String.format(rowTemplate, "NTW_SECRETS_ARE_SET:", Vault_Secrets.getNTW_SECRETS_ARE_SET()));
            sb.append(String.format(rowTemplate, "INFR_SECRETS_ARE_SET:", Vault_Secrets.getINFR_SECRETS_ARE_SET()));
            sb.append("\n");

            sb.append("Load status of secrets:\n");
            
            sb.append(String.format(rowTemplate, "NTW_SECRETS_ARE_SET:", Network_Secrets.getARE_SET()));
            sb.append(String.format(rowTemplate, "INFR_SECRETS_ARE_SET:", Infrastructure_Secrets.getARE_SET()));
        }
        System.out.println();
        System.out.print(sb.toString());
    }    
}
