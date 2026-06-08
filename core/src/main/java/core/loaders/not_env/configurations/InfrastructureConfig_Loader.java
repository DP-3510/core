package core.loaders.not_env.configurations;
// own
import core.tools.debugging.CallerUtil;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;


public class InfrastructureConfig_Loader {
    /* 
    private static void httpRequest() {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(AppConfig.BRIDGE_DB_ADDR + "/bridge/configs/get-owned-by-id?id=" + AppConfig.DB_CONFIG_NAME))
                .header("Request-Maker-Id", AppConfig.APP_NAME)
                .header("Auth-Clear-Key", new String(Secrets.getAUTH_CLEAR_KEY()))
                .GET()
            .build();
            
            response = AppConfig.HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
        }
        catch (Exception e) {
            Universal_DTO exceptionMessage = 
            Universal_DTO.error(LogStatus.EXCEPTION, "Failed send http request to [" + AppConfig.BRIDGE_DB_HOST + "].", e);
            throw new IllegalStateException(exceptionMessage.getLog() + exceptionMessage.getStackTrace());
        }
    }

    private static void readResponse() {
        try {
            if (response.statusCode() != 200) {
                Universal_DTO exceptionMessage = 
                Universal_DTO.error(LogStatus.EXCEPTION, "Response of [" + AppConfig.BRIDGE_DB_HOST + "] is unsuccessfull.");
                throw new IllegalStateException(exceptionMessage.getLog() + exceptionMessage.getStackTrace() + response.body());
            }
        
            mapper = new ObjectMapper();
            configDataNode = mapper.readTree(response.body()).at("/data/configData");
            
            if (configDataNode == null || configDataNode.isMissingNode()) {
                Universal_DTO exceptionMessage = 
                Universal_DTO.error(LogStatus.EXCEPTION, "[" + AppConfig.BRIDGE_DB_HOST + "] response doesn`t contain the [configData] node.");
                throw new IllegalStateException(exceptionMessage.getLog());
            }
        }        
        catch(Exception e) {
            Universal_DTO exceptionMessage = 
            Universal_DTO.error(LogStatus.EXCEPTION, "Failed read response from [" + AppConfig.BRIDGE_DB_HOST + "].", e);
            throw new IllegalStateException(exceptionMessage.getLog() + exceptionMessage.getStackTrace() + response.body());
        }
    }
    */
    public static void processing() {
        ProcessingResult.error(LogStatus.WARNING, "No implementation yet," + CallerUtil.getCaller());
    }
}