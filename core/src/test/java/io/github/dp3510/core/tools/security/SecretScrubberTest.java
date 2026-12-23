package io.github.dp3510.core.tools.security;
// java
// mvn
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
// core
// sdk
// own

public class SecretScrubberTest {

    @Test
    public void testScrubRedactsSensitiveKeyValuePairs() {
        assertEquals("token=<redacted>", SecretScrubber.scrub("token=abc123"));
        assertEquals("password: <redacted>", SecretScrubber.scrub("password: hunter2"));
        assertEquals("api_key=<redacted>", SecretScrubber.scrub("api_key=zz99"));
        assertEquals("connect failed token=<redacted> password=<redacted>",
            SecretScrubber.scrub("connect failed token=abc123 password=hunter2"));
    }

    @Test
    public void testScrubRedactsQuotedValues() {
        assertEquals("password=<redacted>", SecretScrubber.scrub("password=\"hunter2\""));
        assertEquals("passwd = <redacted>", SecretScrubber.scrub("passwd = \"p a s s\""));
        assertEquals("token=<redacted>", SecretScrubber.scrub("token='abc 123'"));
        assertEquals("{\"token\":<redacted>}", SecretScrubber.scrub("{\"token\":\"abc123\"}"));
    }

    @Test
    public void testScrubRedactsBracketWrappedValues() {
        assertEquals("token=<redacted>", SecretScrubber.scrub("token=(abc123)"));
        assertEquals("token=<redacted>", SecretScrubber.scrub("token=[abc123]"));
        assertEquals("token=<redacted>", SecretScrubber.scrub("token={abc123}"));
        assertEquals("token=<redacted>", SecretScrubber.scrub("token=(a b c)"));
    }

    @Test
    public void testScrubRedactsAngleWrappedAndUnterminatedValues() {
        assertEquals("token=<redacted>", SecretScrubber.scrub("token=<abc123>"));
        assertEquals("token=<redacted>", SecretScrubber.scrub("token=\"abc123"));
        assertEquals("token=<redacted>", SecretScrubber.scrub("token='abc123"));
        assertEquals("token=<redacted> tail", SecretScrubber.scrub("token=\"abc123\" tail"));
    }

    @Test
    public void testScrubRedactsUnterminatedAngleValues() {
        assertEquals("token=<redacted>", SecretScrubber.scrub("token=<abc123"));
        assertEquals("token=<redacted>", SecretScrubber.scrub("token=<abc123 def"));
        assertEquals("token=<redacted>; other=secret9", SecretScrubber.scrub("token=<abc123; other=secret9"));
    }

    @Test
    public void testScrubStaysFastOnDenseNonSensitivePairs() {
        StringBuilder pairsBuilder = new StringBuilder();
        for (int i = 0; i < 30000; i++)
            pairsBuilder.append("a=1");
        String pairs = pairsBuilder.toString();

        long start = System.nanoTime();
        String scrubbed = SecretScrubber.scrub(pairs);
        long elapsedMs = (System.nanoTime() - start) / 1000000;

        assertEquals(pairs, scrubbed);
        assertTrue(elapsedMs < 10000, "scrub took " + elapsedMs + " ms on 90k dense k=v input");
    }

    @Test
    public void testScrubStaysFastOnSeparatorFreeRuns() {
        StringBuilder blobBuilder = new StringBuilder();
        for (int i = 0; i < 100000; i++)
            blobBuilder.append('a');
        String blob = blobBuilder.toString();

        StringBuilder wordsBuilder = new StringBuilder();
        for (int i = 0; i < 20000; i++)
            wordsBuilder.append("word ");
        String words = wordsBuilder.toString();

        long start = System.nanoTime();
        String scrubbedBlob = SecretScrubber.scrub(blob);
        String scrubbedWords = SecretScrubber.scrub(words);
        long elapsedMs = (System.nanoTime() - start) / 1000000;

        assertEquals(blob, scrubbedBlob);
        assertEquals(words, scrubbedWords);
        assertTrue(elapsedMs < 10000, "scrub took " + elapsedMs + " ms on 100k separator-free input");
    }

    @Test
    public void testScrubRedactsAuthSchemeCredentials() {
        assertEquals("Authorization: <redacted>", SecretScrubber.scrub("Authorization: Bearer xyz789"));
        assertEquals("Authorization: <redacted>", SecretScrubber.scrub("Authorization: Basic dXNlcjpwYXNz"));
        assertEquals("Proxy-Authorization: <redacted>", SecretScrubber.scrub("Proxy-Authorization: Basic dXNlcjpwYXNz"));
        assertEquals("Authorization: <redacted>", SecretScrubber.scrub("Authorization: Digest username=\"u\", response=\"v\""));
        assertEquals("Bearer <redacted>", SecretScrubber.scrub("Bearer xyz789"));
        assertEquals("Basic <redacted>", SecretScrubber.scrub("Basic dXNlcjpwYXNz"));
        assertEquals("failed Bearer <redacted> retrying", SecretScrubber.scrub("failed Bearer xyz789 retrying"));
    }

    @Test
    public void testScrubRedactsSessionCookieAndJwtKeys() {
        assertEquals("Cookie: <redacted>; theme=dark", SecretScrubber.scrub("Cookie: sessionid=abc123; theme=dark"));
        assertEquals("sessionid=<redacted>", SecretScrubber.scrub("sessionid=abc123"));
        assertEquals("jwt=<redacted>", SecretScrubber.scrub("jwt=eyJhbGciOiJIUzI1NiJ9.x.y"));
        assertEquals("Set-Cookie: <redacted>", SecretScrubber.scrub("Set-Cookie: sessionid=abc123"));
    }

    @Test
    public void testScrubRedactsUriUserInfo() {
        assertEquals("http://<redacted>@example.com/path", SecretScrubber.scrub("http://user:pass@example.com/path"));
        assertEquals("url=http://<redacted>@example.com", SecretScrubber.scrub("url=http://user:pass@example.com"));
    }

    @Test
    public void testScrubFindsNestedSensitivePair() {
        assertEquals("Error: token=<redacted>", SecretScrubber.scrub("Error: token=abc123"));
    }

    @Test
    public void testScrubRedactsPercentEncodedSeparator() {
        String scrubbed = SecretScrubber.scrub("token%3Dabc123");
        assertTrue(scrubbed.contains("<redacted>"));
        assertFalse(scrubbed.contains("abc123"));
    }

    @Test
    public void testScrubKeepsBenignText() {
        String benign = "connection timeout after 30s, retries=3, host=db.internal:5432";
        assertEquals(benign, SecretScrubber.scrub(benign));
        assertNull(SecretScrubber.scrub(null));
        assertEquals("", SecretScrubber.scrub(""));
    }

    @Test
    public void testScrubRedactsQueryParameterSecrets() {
        assertEquals("https://api.example.com/data?token=<redacted>&page=2",
            SecretScrubber.scrub("https://api.example.com/data?token=abc123&page=2"));
    }

    // c-06 — mightContainSecret fast path: trigger characters and
    // auth-scheme keywords gate the regex passes; clean text returns
    // the SAME instance so hot callers can compare by reference
    @Test
    public void testMightContainSecretTriggerCoverage() {
        assertFalse(SecretScrubber.mightContainSecret(null));
        assertFalse(SecretScrubber.mightContainSecret(""));
        assertFalse(SecretScrubber.mightContainSecret("plain log line without triggers"));
        assertTrue(SecretScrubber.mightContainSecret("key=value"));
        assertTrue(SecretScrubber.mightContainSecret("key: value"));
        assertTrue(SecretScrubber.mightContainSecret("token%3Dabc"));
        assertTrue(SecretScrubber.mightContainSecret("http://user@host"));
        assertTrue(SecretScrubber.mightContainSecret("Bearer abc"));
        assertTrue(SecretScrubber.mightContainSecret("failed BASIC auth"));
    }

    @Test
    public void testScrubReturnsSameInstanceWithoutTriggers() {
        String clean = "module started and ready";
        assertSame(clean, SecretScrubber.scrub(clean));
        // trigger present but no sensitive pair — a NEW equal string is
        // acceptable here (the interceptor compares by equals too)
        String benignPairs = "retries=3 host=db.internal";
        assertEquals(benignPairs, SecretScrubber.scrub(benignPairs));
    }

    @Test
    public void testScrubIsIdempotentOnRedactedOutput() {
        String once = SecretScrubber.scrub("password=\"hunter2\" token=abc123");
        assertEquals(once, SecretScrubber.scrub(once));
        assertFalse(SecretScrubber.scrub(once).contains("hunter2"));
        assertFalse(SecretScrubber.scrub(once).contains("abc123"));
    }
}
