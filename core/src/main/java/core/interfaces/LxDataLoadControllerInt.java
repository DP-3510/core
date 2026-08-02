package core.interfaces;
// java
// mvn
// own

public interface LxDataLoadControllerInt {
    public void loadEnvData();
    public void loadRemoteData();

    public void loadEnvSecrets();
    public void loadRemoteSecrets();
}