package core.secrets;
// java
import java.util.Arrays;
// spring
// own

public class Network_Secrets {
    private static char[] KEY_STORE_PWD;
    private static char[] TRUST_STORE_PWD;
    private static boolean ARE_SET = false;

    public static char[] getKEY_STORE_PWD() { return KEY_STORE_PWD; }
    public static char[] getTRUST_STORE_PWD() { return TRUST_STORE_PWD; }
    public static boolean getARE_SET() { return ARE_SET; }

    public static void setKEY_STORE_PWD(char[] newKEY_STORE_PWD) { 
        KEY_STORE_PWD = newKEY_STORE_PWD;
        validate();
    }
    public static void setTRUST_STORE_PWD(char[] newTRUST_STORE_PWD) { 
        TRUST_STORE_PWD = newTRUST_STORE_PWD;
        validate();
    }

    private static void validate() {
        boolean result = true;

        if (KEY_STORE_PWD == null || KEY_STORE_PWD.length == 0)
            result = false;
        if (TRUST_STORE_PWD == null || TRUST_STORE_PWD.length == 0)
            result = false;
        
        ARE_SET = result;
    }
    
    public static void clear() {
        if (KEY_STORE_PWD == null) Arrays.fill(KEY_STORE_PWD, '\0');
        if (TRUST_STORE_PWD == null) Arrays.fill(TRUST_STORE_PWD, '\0');
        
        ARE_SET = false;
    }
}
