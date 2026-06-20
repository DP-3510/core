package core.configs;
// java
// spring
// own

public class Debugging_Configurations {
    
    public static Long TOGGLE_TIME_HOURS = Long.valueOf(0);
    
    public static boolean INFO_OUT_PUT = false;
    public static boolean WARNING_OUT_PUT = true;
    public static boolean ERROR_OUT_PUT = true;
    public static boolean EXCEPTION_OUT_PUT = true;

    public static boolean WERE_LOADED = true;
}
// These configurations have default values, by env / network script loaders, values can be changed.