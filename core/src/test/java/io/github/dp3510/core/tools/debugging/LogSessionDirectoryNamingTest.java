package io.github.dp3510.core.tools.debugging;
// java
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
// mvn
// core
// sdk
// own
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

public class LogSessionDirectoryNamingTest {

    @Test
    public void testIsActiveDateSessionNameMatchesCurrentRunAndLegacyNames() {
        assertTrue(LogSessionDirectoryNaming.isActiveDateSessionName("current-run"));
        assertTrue(LogSessionDirectoryNaming.isActiveDateSessionName("current-run-2"));
        assertTrue(LogSessionDirectoryNaming.isActiveDateSessionName("current-run-10"));
        assertTrue(LogSessionDirectoryNaming.isActiveDateSessionName("<run>"));
        assertTrue(LogSessionDirectoryNaming.isActiveDateSessionName("<run>-3"));

        assertFalse(LogSessionDirectoryNaming.isActiveDateSessionName(null));
        assertFalse(LogSessionDirectoryNaming.isActiveDateSessionName(""));
        assertFalse(LogSessionDirectoryNaming.isActiveDateSessionName("current-run-1"));
        assertFalse(LogSessionDirectoryNaming.isActiveDateSessionName("current-run-02"));
        assertFalse(LogSessionDirectoryNaming.isActiveDateSessionName("current-run-2-extra"));
        assertFalse(LogSessionDirectoryNaming.isActiveDateSessionName("<run>-1"));
        assertFalse(LogSessionDirectoryNaming.isActiveDateSessionName("2026.01.15-01"));
        assertFalse(LogSessionDirectoryNaming.isActiveDateSessionName("random-dir"));
    }

    @Test
    public void testIsArchivedDateSessionNameMatchesCanonicalNamesOnly() {
        assertTrue(LogSessionDirectoryNaming.isArchivedDateSessionName("2026.01.15-01"));
        assertTrue(LogSessionDirectoryNaming.isArchivedDateSessionName("2026.12.31-12"));
        assertTrue(LogSessionDirectoryNaming.isArchivedDateSessionName("2026.01.15-99"));
        assertTrue(LogSessionDirectoryNaming.isArchivedDateSessionName("!2026.01.15-01"));
        assertTrue(LogSessionDirectoryNaming.isArchivedDateSessionName("!2026.01.15-99"));

        assertFalse(LogSessionDirectoryNaming.isArchivedDateSessionName(null));
        assertFalse(LogSessionDirectoryNaming.isArchivedDateSessionName(""));
        assertFalse(LogSessionDirectoryNaming.isArchivedDateSessionName("2026.01.15-1"));
        assertFalse(LogSessionDirectoryNaming.isArchivedDateSessionName("2026.01.15-00"));
        assertFalse(LogSessionDirectoryNaming.isArchivedDateSessionName("2026.01.15-007"));
        assertFalse(LogSessionDirectoryNaming.isArchivedDateSessionName("2026.13.15-01"));
        assertFalse(LogSessionDirectoryNaming.isArchivedDateSessionName("2026.01.32-01"));
        assertFalse(LogSessionDirectoryNaming.isArchivedDateSessionName("!!2026.01.15-01"));
        assertFalse(LogSessionDirectoryNaming.isArchivedDateSessionName("current-run"));
        assertFalse(LogSessionDirectoryNaming.isArchivedDateSessionName("random-dir"));
        assertFalse(LogSessionDirectoryNaming.isArchivedDateSessionName("core.log"));
    }

    @Test
    public void testIsDateSessionDirectoryNameIsUnionOfActiveAndArchived() {
        assertTrue(LogSessionDirectoryNaming.isDateSessionDirectoryName("current-run"));
        assertTrue(LogSessionDirectoryNaming.isDateSessionDirectoryName("current-run-5"));
        assertTrue(LogSessionDirectoryNaming.isDateSessionDirectoryName("<run>-2"));
        assertTrue(LogSessionDirectoryNaming.isDateSessionDirectoryName("2026.01.15-01"));
        assertTrue(LogSessionDirectoryNaming.isDateSessionDirectoryName("!2026.01.15-03"));

        assertFalse(LogSessionDirectoryNaming.isDateSessionDirectoryName(null));
        assertFalse(LogSessionDirectoryNaming.isDateSessionDirectoryName(""));
        assertFalse(LogSessionDirectoryNaming.isDateSessionDirectoryName("market-data-collector-2026.12.15-143052"));
        assertFalse(LogSessionDirectoryNaming.isDateSessionDirectoryName("random-dir"));
    }

    @Test
    public void testIsAppSessionDirectoryNameUsesExclusion() {
        assertTrue(LogSessionDirectoryNaming.isAppSessionDirectoryName("market-data-collector-2026.12.15-143052"));
        assertTrue(LogSessionDirectoryNaming.isAppSessionDirectoryName("app-2026.12.15-143052-2"));
        assertTrue(LogSessionDirectoryNaming.isAppSessionDirectoryName("my_app.v2-2026.01.01-000000"));
        assertTrue(LogSessionDirectoryNaming.isAppSessionDirectoryName("random-dir"));

        assertFalse(LogSessionDirectoryNaming.isAppSessionDirectoryName(null));
        assertFalse(LogSessionDirectoryNaming.isAppSessionDirectoryName(""));
        assertFalse(LogSessionDirectoryNaming.isAppSessionDirectoryName("current-run"));
        assertFalse(LogSessionDirectoryNaming.isAppSessionDirectoryName("current-run-2"));
        assertFalse(LogSessionDirectoryNaming.isAppSessionDirectoryName("<run>"));
        assertFalse(LogSessionDirectoryNaming.isAppSessionDirectoryName("2026.01.15-01"));
        assertFalse(LogSessionDirectoryNaming.isAppSessionDirectoryName("!2026.01.15-01"));
    }

    @Test
    public void testIsActiveRunCollisionIndexRequiresCanonicalSuffix() {
        assertTrue(LogSessionDirectoryNaming.isActiveRunCollisionIndex("2"));
        assertTrue(LogSessionDirectoryNaming.isActiveRunCollisionIndex("10"));

        assertFalse(LogSessionDirectoryNaming.isActiveRunCollisionIndex(null));
        assertFalse(LogSessionDirectoryNaming.isActiveRunCollisionIndex(""));
        assertFalse(LogSessionDirectoryNaming.isActiveRunCollisionIndex("1"));
        assertFalse(LogSessionDirectoryNaming.isActiveRunCollisionIndex("02"));
        assertFalse(LogSessionDirectoryNaming.isActiveRunCollisionIndex("0"));
        assertFalse(LogSessionDirectoryNaming.isActiveRunCollisionIndex("-2"));
        assertFalse(LogSessionDirectoryNaming.isActiveRunCollisionIndex("2x"));
    }

    @Test
    public void testParseCanonicalArchivedIndex() {
        assertEquals(1, LogSessionDirectoryNaming.parseCanonicalArchivedIndex("01"));
        assertEquals(9, LogSessionDirectoryNaming.parseCanonicalArchivedIndex("09"));
        assertEquals(10, LogSessionDirectoryNaming.parseCanonicalArchivedIndex("10"));
        assertEquals(99, LogSessionDirectoryNaming.parseCanonicalArchivedIndex("99"));

        assertEquals(0, LogSessionDirectoryNaming.parseCanonicalArchivedIndex(null));
        assertEquals(0, LogSessionDirectoryNaming.parseCanonicalArchivedIndex(""));
        assertEquals(0, LogSessionDirectoryNaming.parseCanonicalArchivedIndex("1"));
        assertEquals(0, LogSessionDirectoryNaming.parseCanonicalArchivedIndex("00"));
        assertEquals(0, LogSessionDirectoryNaming.parseCanonicalArchivedIndex("007"));
        assertEquals(0, LogSessionDirectoryNaming.parseCanonicalArchivedIndex("1x"));
        assertEquals(0, LogSessionDirectoryNaming.parseCanonicalArchivedIndex("99999999999"));
    }

    @Test
    public void testFormatRunIndexPadsBelowTen() {
        assertEquals("01", LogSessionDirectoryNaming.formatRunIndex(1));
        assertEquals("09", LogSessionDirectoryNaming.formatRunIndex(9));
        assertEquals("10", LogSessionDirectoryNaming.formatRunIndex(10));
        assertEquals("123", LogSessionDirectoryNaming.formatRunIndex(123));
    }

    @Test
    public void testFormatArchivedDateSessionNameBuildsCanonicalNames() {
        assertEquals("2026.12.15-01", LogSessionDirectoryNaming.formatArchivedDateSessionName("2026.12.15", 1, false));
        assertEquals("2026.12.15-12", LogSessionDirectoryNaming.formatArchivedDateSessionName("2026.12.15", 12, false));
        assertEquals("!2026.12.15-03", LogSessionDirectoryNaming.formatArchivedDateSessionName("2026.12.15", 3, true));
    }

    @Test
    public void testSanitizeAppSessionSlug() {
        assertEquals("app", LogSessionDirectoryNaming.sanitizeAppSessionSlug(null));
        assertEquals("app", LogSessionDirectoryNaming.sanitizeAppSessionSlug(""));
        assertEquals("app", LogSessionDirectoryNaming.sanitizeAppSessionSlug("not-set"));
        assertEquals("app", LogSessionDirectoryNaming.sanitizeAppSessionSlug("!!!"));
        assertEquals("app", LogSessionDirectoryNaming.sanitizeAppSessionSlug("   "));

        assertEquals("market-data-collector", LogSessionDirectoryNaming.sanitizeAppSessionSlug("Market Data Collector"));
        assertEquals("market-data-collector", LogSessionDirectoryNaming.sanitizeAppSessionSlug("market--data--collector"));
        assertEquals("market-data-collector", LogSessionDirectoryNaming.sanitizeAppSessionSlug("  market data collector  "));
        assertEquals("my_app.v2", LogSessionDirectoryNaming.sanitizeAppSessionSlug("My_App.v2"));
        assertEquals("app-2", LogSessionDirectoryNaming.sanitizeAppSessionSlug("App 2"));
        assertEquals("collector-2026", LogSessionDirectoryNaming.sanitizeAppSessionSlug("Collector/2026"));
    }

    @Test
    public void testFormatAppSessionDirectoryName() {
        ZonedDateTime timestamp = ZonedDateTime.of(2026, 12, 15, 14, 30, 52, 0, ZoneId.systemDefault());

        assertEquals("market-data-collector-2026.12.15-0",
            LogSessionDirectoryNaming.formatAppSessionDirectoryName("Market Data Collector", timestamp, 0));
        assertEquals("app-2026.12.15-7",
            LogSessionDirectoryNaming.formatAppSessionDirectoryName(null, timestamp, 7));
        assertEquals("my_app.v2-2026.12.15-42",
            LogSessionDirectoryNaming.formatAppSessionDirectoryName("My_App.v2", timestamp, 42));
    }

    @Test
    public void testFormattedAppSessionNameIsNotMisclassifiedAsDateSession() {
        ZonedDateTime timestamp = ZonedDateTime.of(2026, 12, 15, 14, 30, 52, 0, ZoneId.systemDefault());
        String directoryName = LogSessionDirectoryNaming.formatAppSessionDirectoryName("2026.12.15", timestamp, 0);

        assertFalse(LogSessionDirectoryNaming.isDateSessionDirectoryName(directoryName));
        assertTrue(LogSessionDirectoryNaming.isAppSessionDirectoryName(directoryName));
    }

    @Test
    public void testParseAppSessionRunIndex() {
        assertEquals(0, LogSessionDirectoryNaming.parseAppSessionRunIndex("app-2026.12.15-0", "app", "2026.12.15"));
        assertEquals(7, LogSessionDirectoryNaming.parseAppSessionRunIndex("app-2026.12.15-7", "app", "2026.12.15"));
        assertEquals(42, LogSessionDirectoryNaming.parseAppSessionRunIndex("my-app-2026.12.15-42", "my-app", "2026.12.15"));

        // legacy timestamp names are never indexes
        assertEquals(-1, LogSessionDirectoryNaming.parseAppSessionRunIndex("app-2026.12.15-143052", "app", "2026.12.15"));
        assertEquals(-1, LogSessionDirectoryNaming.parseAppSessionRunIndex("app-2026.12.15-000000", "app", "2026.12.15"));
        // wrong date, wrong slug, foreign shapes
        assertEquals(-1, LogSessionDirectoryNaming.parseAppSessionRunIndex("app-2026.12.16-0", "app", "2026.12.15"));
        assertEquals(-1, LogSessionDirectoryNaming.parseAppSessionRunIndex("other-2026.12.15-0", "app", "2026.12.15"));
        assertEquals(-1, LogSessionDirectoryNaming.parseAppSessionRunIndex("app-2026.12.15-0-2", "app", "2026.12.15"));
        assertEquals(-1, LogSessionDirectoryNaming.parseAppSessionRunIndex("app-2026.12.15-x", "app", "2026.12.15"));
        assertEquals(-1, LogSessionDirectoryNaming.parseAppSessionRunIndex(null, "app", "2026.12.15"));
    }

    @Test
    public void testNextAppSessionRunIndex() {
        assertEquals(0, LogSessionDirectoryNaming.nextAppSessionRunIndex(List.of(), "app", "2026.12.15"));
        assertEquals(0, LogSessionDirectoryNaming.nextAppSessionRunIndex(
            List.of("app-2026.12.14-9", "other-2026.12.15-5", "app-2026.12.15-143052", "random-dir"),
            "app", "2026.12.15"));
        assertEquals(3, LogSessionDirectoryNaming.nextAppSessionRunIndex(
            List.of("app-2026.12.15-0", "app-2026.12.15-2", "app-2026.12.15-143052"),
            "app", "2026.12.15"));
        assertEquals(10, LogSessionDirectoryNaming.nextAppSessionRunIndex(
            List.of("app-2026.12.15-9"), "app", "2026.12.15"));
    }

    @Test
    public void testHasAppSessionIndexSuffix() {
        assertTrue(LogSessionDirectoryNaming.hasAppSessionIndexSuffix("app-2026.12.15-0"));
        assertTrue(LogSessionDirectoryNaming.hasAppSessionIndexSuffix("my-app-2026.12.15-42"));
        // legacy timestamp names satisfy the tail shape too — consumers
        // disambiguate by trying the timestamp parse first
        assertTrue(LogSessionDirectoryNaming.hasAppSessionIndexSuffix("app-2026.12.15-143052"));

        assertFalse(LogSessionDirectoryNaming.hasAppSessionIndexSuffix(null));
        assertFalse(LogSessionDirectoryNaming.hasAppSessionIndexSuffix(""));
        assertFalse(LogSessionDirectoryNaming.hasAppSessionIndexSuffix("app-2026.12.15"));
        assertFalse(LogSessionDirectoryNaming.hasAppSessionIndexSuffix("app-2026.12.15-x"));
        assertFalse(LogSessionDirectoryNaming.hasAppSessionIndexSuffix("app-2026.13.15-0"));
        assertFalse(LogSessionDirectoryNaming.hasAppSessionIndexSuffix("2026.12.15-01"));
        assertFalse(LogSessionDirectoryNaming.hasAppSessionIndexSuffix("current-run"));
        assertFalse(LogSessionDirectoryNaming.hasAppSessionIndexSuffix("app-2026.12.15-0-2"));
    }
}
