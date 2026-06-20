package core.secrets;
// java
import java.util.Arrays;
// spring
// own

public class Vault_Secrets {
    private static char[] NTW_VAULT_SECRET_PATH;
    private static char[] NTW_VAULT_SECRET_TOKEN;
    private static boolean NTW_SECRETS_ARE_SET = false;

    private static char[] INFR_VAULT_SECRET_PATH;
    private static char[] INFR_VAULT_SECRET_TOKEN;
    private static boolean INFR_SECRETS_ARE_SET = false;

    public static char[] getNTW_VAULT_SECRET_PATH() { return NTW_VAULT_SECRET_PATH; }
    public static char[] getNTW_VAULT_SECRET_TOKEN() { return NTW_VAULT_SECRET_TOKEN; }
    
    public static char[] getINFR_VAULT_SECRET_PATH() { return INFR_VAULT_SECRET_PATH; }
    public static char[] getINFR_VAULT_SECRET_TOKEN() { return INFR_VAULT_SECRET_TOKEN; }

    public static boolean getNTW_SECRETS_ARE_SET() { return NTW_SECRETS_ARE_SET; }
    public static boolean getINFR_SECRETS_ARE_SET() { return INFR_SECRETS_ARE_SET; }


    public static void setNTW_VAULT_SECRET_PATH(char[] newNTW_VAULT_SECRET_PATH) { 
        NTW_VAULT_SECRET_PATH = newNTW_VAULT_SECRET_PATH;
        validateNTW_VAULT_SECRETS();
    }
    
    public static void setNTW_VAULT_SECRET_TOKEN(char[] newNTW_VAULT_SECRET_TOKEN) { 
        NTW_VAULT_SECRET_TOKEN = newNTW_VAULT_SECRET_TOKEN;
        validateNTW_VAULT_SECRETS();
    }
    

    public static void setINFR_VAULT_SECRET_PATH(char[] newINFR_VAULT_SECRET_PATH) { 
        INFR_VAULT_SECRET_PATH = newINFR_VAULT_SECRET_PATH;
        validateINFR_VAULT_SECRETS();
    }

    public static void setINFR_VAULT_SECRET_TOKEN(char[] newINFR_VAULT_SECRET_TOKEN) { 
        INFR_VAULT_SECRET_TOKEN = newINFR_VAULT_SECRET_TOKEN;
        validateINFR_VAULT_SECRETS();
    }
    
    private static void validateNTW_VAULT_SECRETS() {
        boolean result = true;

        if (NTW_VAULT_SECRET_PATH == null || NTW_VAULT_SECRET_PATH.length == 0)
            result = false;
        if (NTW_VAULT_SECRET_TOKEN == null || NTW_VAULT_SECRET_TOKEN.length == 0)
            result = false;
        
        NTW_SECRETS_ARE_SET = result;
    }

    private static void validateINFR_VAULT_SECRETS() {
        boolean result = true;

        if (INFR_VAULT_SECRET_PATH == null || INFR_VAULT_SECRET_PATH.length == 0)
            result = false;
        if (INFR_VAULT_SECRET_TOKEN == null || INFR_VAULT_SECRET_TOKEN.length == 0)
            result = false;
        
        INFR_SECRETS_ARE_SET = result;   
    }

    public static void clearNTW_VAULT_SECRETS() {
        if (NTW_VAULT_SECRET_PATH != null) Arrays.fill(NTW_VAULT_SECRET_PATH, '\0');
        if (NTW_VAULT_SECRET_TOKEN != null)Arrays.fill(NTW_VAULT_SECRET_TOKEN, '\0');
        
        NTW_SECRETS_ARE_SET = false;
    }
    
    public static void clearINFR_VAULT_SECRETS() {
        if (INFR_VAULT_SECRET_PATH != null) Arrays.fill(INFR_VAULT_SECRET_PATH, '\0');
        if (INFR_VAULT_SECRET_TOKEN != null) Arrays.fill(INFR_VAULT_SECRET_TOKEN, '\0');
        
        INFR_SECRETS_ARE_SET = false;
    }
    
}
