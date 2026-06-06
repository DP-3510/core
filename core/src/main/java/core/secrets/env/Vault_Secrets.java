package core.secrets.env;
// java
import java.util.Arrays;

public class Vault_Secrets {
    private static char[] VAULT_SECRET_PATH;
    private static char[] VAULT_SECRET_TOKEN;

    private static boolean ARE_SET = false;

    public static char[] getVAULT_SECRET_PATH() { return VAULT_SECRET_PATH; }
    public static char[] getVAULT_SECRET_TOKEN() { return VAULT_SECRET_TOKEN; }
    public static boolean getARE_SET() { return ARE_SET; }

    public static void setVAULT_SECRET_PATH(char[] newVAULT_SECRET_PATH) { 
        newVAULT_SECRET_PATH = VAULT_SECRET_PATH; 
        validate();
    }
    public static void setVAULT_SECRET_TOKEN(char[] newVAULT_SECRET_TOKEN) { 
        newVAULT_SECRET_TOKEN = VAULT_SECRET_TOKEN; 
        validate();
    }

    private static void validate() {
        boolean result = true;

        if (VAULT_SECRET_PATH == null || VAULT_SECRET_PATH.length == 0)
            result = false;
        if (VAULT_SECRET_TOKEN == null || VAULT_SECRET_TOKEN.length == 0) 
            result = false;
    
        ARE_SET = result;
    }

    public static void clear() {
        Arrays.fill(VAULT_SECRET_PATH, '\0');
        Arrays.fill(VAULT_SECRET_TOKEN, '\0');
        
        ARE_SET = false;
    }
}
