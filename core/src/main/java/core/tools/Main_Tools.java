package core.tools;
// java
import java.util.Scanner;

import javax.sound.sampled.Line;

// spring
import com.fasterxml.jackson.databind.ObjectMapper;
// own
import core.clients.*;
import core.configs.Network_Configurations;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class Main_Tools {
    public static ObjectMapper OBJECT_MAPPER;
    public static Scanner SCANNER;
    
    public static void tryTobuildBasicTools() {
        try {
            OBJECT_MAPPER = new ObjectMapper();
            SCANNER = new Scanner(System.in);

            ProcessingResult.success(LogStatus.INFO, "Basic tools were build successfully.");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building basic tools, ", e);
        }
    }

    public static void tryToBuildHttpClients() {
        try {
            if (Network_Configurations.WERE_LOADED) {
                CustomClient.tryToBuild();
                DefaultClient.tryToBuild();
                TrustEveryOneClient.tryToBuild();
            }
            ProcessingResult.success(LogStatus.INFO, "Http clients were build successfully.");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while http clients, ", e);
        }
    }
}
