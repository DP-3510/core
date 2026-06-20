package core.secrets;
// java
import java.util.Arrays;
// spring
// own

public class Infrastructure_Secrets {
    private static char[] APP_AUTH_CLEAR_KEY;
    private static char[] APP_ACCESS_TOKEN;

    private static boolean ARE_SET = false;

    public static char[] getAPP_AUTH_CLEAR_KEY() { return APP_AUTH_CLEAR_KEY; }
    public static char[] getAPP_ACCESS_TOKEN() { return APP_ACCESS_TOKEN; }
    public static boolean getARE_SET() { return ARE_SET; }

    public static void setAPP_AUTH_CLEAR_KEY(char[] newAPP_AUTH_CLEAR_KEY) { 
        APP_AUTH_CLEAR_KEY = newAPP_AUTH_CLEAR_KEY; 
        validate();
    }
    
    public static void setAPP_ACCESS_TOKEN(char[] newAPP_ACCESS_TOKEN) { 
        APP_ACCESS_TOKEN = newAPP_ACCESS_TOKEN; 
        validate();
    }

    private static void validate() {
        Boolean result = true;

        if (APP_AUTH_CLEAR_KEY == null || APP_AUTH_CLEAR_KEY.length == 0)
            result = false;
        if (APP_ACCESS_TOKEN == null || APP_ACCESS_TOKEN.length == 0)
            result = false;

        ARE_SET = result;
    }

    public static void clear() {
        if (APP_AUTH_CLEAR_KEY != null) Arrays.fill(APP_AUTH_CLEAR_KEY, '\0');
        if (APP_ACCESS_TOKEN != null) Arrays.fill(APP_ACCESS_TOKEN, '\0');
        
        ARE_SET = false;
    }
}
