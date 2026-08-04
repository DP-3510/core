package core.terminal.available_commands.configurations_secrets_managment;
// java
// mvn
// own
import core.interfaces.LxCommandInt;
import core.loaders.DataLoadController;

public class LoadSecretsAnyWayCommand implements LxCommandInt {
    @Override
    public void processing() {
        DataLoadController dataLoadController = new DataLoadController();
        dataLoadController.loadEnvSecrets();
        dataLoadController.loadRemoteSecrets();
    }
}
