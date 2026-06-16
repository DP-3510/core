package core.terminal.available_commands.configurations_secrets_managment;
// own
import core.interfaces.Command_Int;
import core.loaders.BaseDataLoadController;
import core.loaders.env.secrets.VaultSecrets_EnvLoader;

public class LoadSecretsAnyWay_Command implements Command_Int {
    @Override
    public void processing() {
        VaultSecrets_EnvLoader.processing();
        BaseDataLoadController.tryToLoadNetworkSecrets();
        BaseDataLoadController.tryToLoadInfrastructureSecrets();
    }
}
