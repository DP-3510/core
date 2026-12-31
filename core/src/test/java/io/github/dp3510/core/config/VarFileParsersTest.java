package io.github.dp3510.core.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.dp3510.core.interfaces.variables.LxVarFileParserInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// VarFileParsersTest — hermetic unit coverage of the built-in
// LxVarFileParserInt formats (conf/json/properties/txt) and the
// VarFileParserRegistry lookup/registration contract.
class VarFileParsersTest {

    @TempDir
    Path tempDir;

    private Path write(String name, String content) throws Exception {
        Path file = tempDir.resolve(name);
        Files.writeString(file, content);
        return file;
    }

    private static LxVarFileParserInt parser(String formatId) {
        LxVarFileParserInt parser = VarFileParserRegistry.find(formatId);
        assertNotNull(parser, "built-in format [" + formatId + "] must be registered");
        return parser;
    }

    // SECTION — registry contract

    @Test
    void builtinsAreRegisteredWithExtensions() {
        assertNotNull(VarFileParserRegistry.find("conf"));
        assertNotNull(VarFileParserRegistry.find("json"));
        assertNotNull(VarFileParserRegistry.find("properties"));
        assertNotNull(VarFileParserRegistry.find("txt"));
        assertEquals("conf", VarFileParserRegistry.find("CONF").formatId(),
            "format ids resolve case-insensitively");
        assertEquals("conf", VarFileParserRegistry.findForFileName("app.conf").formatId());
        assertEquals("json", VarFileParserRegistry.findForFileName("app.JSON").formatId());
        assertEquals("properties", VarFileParserRegistry.findForFileName("app.properties").formatId());
        assertEquals("txt", VarFileParserRegistry.findForFileName("app.txt").formatId());
        // docker-compat: the legacy "dotenv" format id and ".env"
        // extension stay registered over the SAME conf grammar
        assertEquals("dotenv", VarFileParserRegistry.find("dotenv").formatId());
        assertEquals("dotenv", VarFileParserRegistry.findForFileName("app.env").formatId());
        assertNull(VarFileParserRegistry.findForFileName("app.unsupported"));
        assertNull(VarFileParserRegistry.find("yaml"));
        assertTrue(VarFileParserRegistry.formatIds().containsAll(
            java.util.Set.of("conf", "dotenv", "json", "properties", "txt")));
    }

    @Test
    void registrationIsIdentityAndClaimChecked() {
        LxVarFileParserInt conf = parser("conf");

        // same instance, same id -> warning-level no-op rejection
        ProcessingResult<Boolean> same = VarFileParserRegistry.register(conf);
        assertFalse(same.getSuccess());

        // a foreign parser under a claimed format id -> honest error
        ProcessingResult<Boolean> conflict = VarFileParserRegistry.register(
            new LxVarFileParserInt() {
                @Override public String formatId() { return "conf"; }
                @Override public ProcessingResult<java.util.Map<String, String>> parseFile(Path file) {
                    return ProcessingResult.success("x", java.util.Map.of());
                }
            });
        assertFalse(conflict.getSuccess());

        // an extension already claimed -> honest error
        ProcessingResult<Boolean> extConflict = VarFileParserRegistry.register(
            new LxVarFileParserInt() {
                @Override public String formatId() { return "test-only-format"; }
                @Override public ProcessingResult<java.util.Map<String, String>> parseFile(Path file) {
                    return ProcessingResult.success("x", java.util.Map.of());
                }
            }, ".conf");
        assertFalse(extConflict.getSuccess());
        // and the rejected registration left NO partial claim
        assertNull(VarFileParserRegistry.find("test-only-format"));
    }

    // SECTION — conf adapter

    @Test
    void confParserDelegatesTheCanonicalGrammar() throws Exception {
        Path file = write("a.conf",
            "A=1\nB='single'\nC=\"double\"\nexport D=4\nE= # inline\n");

        ProcessingResult<java.util.Map<String, String>> parsed =
            parser("conf").parseFile(file);

        assertTrue(parsed.getSuccess(), parsed.getMessage());
        assertEquals("1", parsed.getData().get("A"));
        assertEquals("single", parsed.getData().get("B"));
        assertEquals("double", parsed.getData().get("C"));
        assertEquals("4", parsed.getData().get("D"));
        assertEquals("", parsed.getData().get("E"));
    }

    // SECTION — txt parser

    @Test
    void txtParserFlatGrammar() throws Exception {
        Path file = write("a.txt", "A=1\nB=two words\n# comment\n\nC=\n");

        ProcessingResult<java.util.Map<String, String>> parsed =
            parser("txt").parseFile(file);

        assertTrue(parsed.getSuccess(), parsed.getMessage());
        assertEquals("1", parsed.getData().get("A"));
        assertEquals("two words", parsed.getData().get("B"));
        assertEquals("", parsed.getData().get("C"));
        assertEquals(3, parsed.getData().size());
    }

    @Test
    void txtParserRejectsMalformedDuplicateAndMissing() throws Exception {
        assertFalse(parser("txt").parseFile(write("bad.txt", "NOEQUALS\n")).getSuccess());
        assertFalse(parser("txt").parseFile(write("dup.txt", "A=1\nA=2\n")).getSuccess());
        assertFalse(parser("txt").parseFile(write("badkey.txt", "1BAD=x\n")).getSuccess());
        assertFalse(parser("txt").parseFile(tempDir.resolve("absent.txt")).getSuccess());
        assertFalse(parser("txt").parseFile(null).getSuccess());
    }

    // SECTION — properties parser

    @Test
    void propertiesParserFlatGrammar() throws Exception {
        Path file = write("a.properties",
            "A=1\nB:two words\n# hash\n! bang\nC = spaced \n");

        ProcessingResult<java.util.Map<String, String>> parsed =
            parser("properties").parseFile(file);

        assertTrue(parsed.getSuccess(), parsed.getMessage());
        assertEquals("1", parsed.getData().get("A"));
        assertEquals("two words", parsed.getData().get("B"));
        assertEquals("spaced", parsed.getData().get("C"));
        assertEquals(3, parsed.getData().size());
    }

    @Test
    void propertiesParserRejectsMalformedAndDuplicate() throws Exception {
        assertFalse(parser("properties").parseFile(write("bad.properties", "NOSEP\n")).getSuccess());
        assertFalse(parser("properties").parseFile(write("dup.properties", "A=1\nA:2\n")).getSuccess());
        assertFalse(parser("properties").parseFile(write("empty.properties", "=nokey\n")).getSuccess());
    }

    // SECTION — json parser

    @Test
    void jsonParserFlatStringObject() throws Exception {
        Path file = write("a.json",
            "{\n  \"A\": \"1\",\n  \"B KEY\": \"two words\",\n  \"C\": \"\"\n}");

        ProcessingResult<java.util.Map<String, String>> parsed =
            parser("json").parseFile(file);

        assertTrue(parsed.getSuccess(), parsed.getMessage());
        assertEquals("1", parsed.getData().get("A"));
        assertEquals("two words", parsed.getData().get("B KEY"));
        assertEquals("", parsed.getData().get("C"));
        assertEquals(3, parsed.getData().size());
    }

    @Test
    void jsonParserRejectsNonFlatDuplicateAndMalformed() throws Exception {
        // duplicate field
        assertFalse(parser("json").parseFile(
            write("dup.json", "{\"A\":\"1\",\"A\":\"2\"}")).getSuccess());
        // non-string value
        assertFalse(parser("json").parseFile(
            write("num.json", "{\"A\":1}")).getSuccess());
        // nested object
        assertFalse(parser("json").parseFile(
            write("nest.json", "{\"A\":{\"B\":\"x\"}}")).getSuccess());
        // root not an object
        assertFalse(parser("json").parseFile(
            write("arr.json", "[\"A\"]")).getSuccess());
        // malformed json
        assertFalse(parser("json").parseFile(
            write("broken.json", "{\"A\":")).getSuccess());
        // trailing content
        assertFalse(parser("json").parseFile(
            write("trail.json", "{\"A\":\"1\"} extra")).getSuccess());
        // missing file
        assertFalse(parser("json").parseFile(tempDir.resolve("absent.json")).getSuccess());
    }

    @Test
    void parsersNeverLeakValuesIntoFailureMessages() throws Exception {
        // diagnostics name file + key, never the value — a secret-
        // looking value must not appear in the error message
        Path file = write("leak.properties", "GOOD=super-secret-value\n=bad\n");

        ProcessingResult<java.util.Map<String, String>> parsed =
            parser("properties").parseFile(file);

        assertFalse(parsed.getSuccess());
        assertFalse(parsed.getMessage().contains("super-secret-value"),
            "parse failures must never echo file values");
    }
}
