package io.github.dp3510.core;
// java
import java.io.File;
import java.lang.reflect.Method;
import java.net.URL;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
// mvn
import org.junit.jupiter.api.Test;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
// core
// sdk
// own
import io.github.dp3510.core.core.CoreBootstrapModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.setters.SslSetterModule;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class PublicCoordinatesTest {

    private static final String CORE_PACKAGE_ROOT = "io.github.dp3510.core";
    private static final String CORE_CLASS_PATH_ROOT = "io/github/dp3510/core/";

    @Test
    public void testRepresentativePublicClassesUseNewPackageRoot() {
        assertPublicCorePackage(CoreBootstrapModule.class);
        assertPublicCorePackage(ModuleManager.class);
        assertPublicCorePackage(LxEnvironmentInt.class);
        assertPublicCorePackage(ProcessingResult.class);
        assertPublicCorePackage(SslSetterModule.class);
    }

    @Test
    public void testCompiledCoreClassesRemainInPublicPackageTree() throws Exception {
        Path classesRoot = findClassesRoot();
        ArrayList<Path> classFiles = new ArrayList<>();
        collectClassFiles(classesRoot.toFile(), classFiles);

        int topLevelClassCount = 0;
        ArrayList<String> violations = new ArrayList<>();
        for (int i = 0; i < classFiles.size(); i++) {
            String relativeName = classesRoot.relativize(classFiles.get(i)).toString().replace(File.separatorChar, '/');
            if (!relativeName.startsWith(CORE_CLASS_PATH_ROOT))
                violations.add(relativeName);
            if (!relativeName.contains("$"))
                topLevelClassCount++;
        }

        assertTrue(topLevelClassCount >= 83, "Expected at least [83] compiled top-level core classes but found [" + topLevelClassCount + "].");
        assertTrue(violations.isEmpty(), "Compiled core classes outside [" + CORE_PACKAGE_ROOT + "] were found: " + violations);
    }

    @Test
    public void testPublicObjectMapperApiUsesJackson3Type() throws Exception {
        Method getter = ModuleManager.class.getMethod("getObjectMapper");
        assertEquals("tools.jackson.databind", getter.getReturnType().getPackageName());
        assertEquals("tools.jackson.databind.ObjectMapper", getter.getReturnType().getName());

        Method setter = ModuleManager.class.getMethod("setObjectMapper", ObjectMapper.class);
        assertEquals(1, setter.getParameterCount());
        assertEquals("tools.jackson.databind", setter.getParameterTypes()[0].getPackageName());
        assertEquals("tools.jackson.databind.ObjectMapper", setter.getParameterTypes()[0].getName());
    }

    @Test
    public void testTomcatFactoryTypeUsesBoot4Package() {
        assertEquals("org.springframework.boot.tomcat.servlet", TomcatServletWebServerFactory.class.getPackageName());
        assertEquals("org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory", TomcatServletWebServerFactory.class.getName());

        Method customizeMethod = findSslSetterCustomizeMethod();
        assertNotNull(customizeMethod, "The public SslSetterModule customize method was not found.");
        assertEquals("org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory", customizeMethod.getParameterTypes()[0].getName());
    }

    private void assertPublicCorePackage(
        Class<?> type
    ) {
        assertTrue(type.getPackageName().startsWith(CORE_PACKAGE_ROOT), "Class [" + type.getName() + "] is outside [" + CORE_PACKAGE_ROOT + "].");
    }

    private Path findClassesRoot() throws Exception {
        String resourceName = ModuleManager.class.getName().replace('.', '/') + ".class";
        URL resource = ModuleManager.class.getResource("/" + resourceName);
        assertNotNull(resource, "Compiled ModuleManager class resource was not found.");
        assertEquals("file", resource.getProtocol(), "Compiled ModuleManager must be scanned from class files.");

        Path classFile = Paths.get(resource.toURI());
        Path classesRoot = classFile.getParent();
        int packageSegments = ModuleManager.class.getPackageName().split("\\.").length;
        for (int i = 0; i < packageSegments; i++) {
            classesRoot = classesRoot.getParent();
            assertNotNull(classesRoot, "Compiled classes root could not be resolved.");
        }
        return classesRoot;
    }

    private void collectClassFiles(
        File file,
        ArrayList<Path> classFiles
    ) {
        if (file == null)
            return;

        if (file.isFile()) {
            if (file.getName().endsWith(".class"))
                classFiles.add(file.toPath());
            return;
        }

        File[] children = file.listFiles();
        if (children == null)
            return;

        for (int i = 0; i < children.length; i++) {
            collectClassFiles(children[i], classFiles);
        }
    }

    private Method findSslSetterCustomizeMethod() {
        Method[] methods = SslSetterModule.class.getMethods();
        for (int i = 0; i < methods.length; i++) {
            if (!methods[i].getName().equals("customize"))
                continue;
            if (methods[i].getParameterCount() != 1)
                continue;
            if (methods[i].isSynthetic())
                continue;
            return methods[i];
        }
        return null;
    }
}
