package io.github.dp3510.core.tools;
// java
import java.io.InputStream;
import java.util.Properties;
// mvn
// own

public final class CoreVersion {

    private static final String UNKNOWN_VERSION = "unknown";
    private static final String VERSION = loadVersion();

    private CoreVersion() {

    }

    public static String get() {
        return VERSION;
    }

    private static String loadVersion() {
        try (InputStream inputStream = CoreVersion.class.getClassLoader().getResourceAsStream("core-version.properties")) {
            if (inputStream == null)
                return UNKNOWN_VERSION;

            Properties properties = new Properties();
            properties.load(inputStream);

            String version = properties.getProperty("core.version");
            if (version == null || version.isBlank())
                return UNKNOWN_VERSION;

            return version.trim();
        }
        catch (Exception e) {
            return UNKNOWN_VERSION;
        }
    }
}
