package io.github.dp3510.core.tools;
// java
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * One-shot live probe for DECLARED secret environment variables
 * (secret-zero s4, see {@link SecretEnvKeys}).
 *
 * <p>Purpose: {@code EnvironmentModule.system()} no longer retains a
 * second {@code String} copy of declared secret env values, so secret
 * consumers read them through this probe instead — the value is
 * materialized ONCE as {@code char[]}, the caller owns and wipes it, and
 * no {@code String} for the value is ever created on the primary path.
 *
 * <p>Sources, in order:
 * <ol>
 *   <li><b>Primary (Linux):</b> {@code /proc/self/environ} — raw
 *   NUL-separated {@code KEY=value} bytes parsed directly into
 *   {@code char[]}. The environ {@code byte[]} is wiped in
 *   {@code finally} on EVERY path. Parser contract:
 *   <ul>
 *     <li>the LAST entry may lack the terminating NUL (end-of-buffer is
 *     a valid entry terminator);</li>
 *     <li>duplicate keys: FIRST occurrence wins (deterministic);</li>
 *     <li>a READABLE proc environ is authoritative — a declared key
 *     absent from it is a genuine miss and returns the missing-key
 *     error with NO {@code getenv} fallback (a fallback would mask
 *     proc/kernel inconsistencies);</li>
 *     <li>entries without {@code '='} or with empty names are skipped.</li>
 *   </ul></li>
 *   <li><b>Fallback (non-Linux / proc unreadable):</b>
 *   {@code System.getenv(key)} — the JVM's own env view. The transient
 *   {@code String} is converted to {@code char[]} and dereferenced
 *   locally; it is NOT retained by core (GC-bound, same accepted class
 *   as request-build Strings). The JVM's {@code ProcessEnvironment}
 *   copy is the documented floor either way.</li>
 * </ol>
 *
 * <p>All failures surface as error {@link ProcessingResult}s or {@code
 * false} — this class never throws for probe problems, and messages
 * carry the KEY only (keys are not secret), never the value.
 *
 * @since 2.0.0
 */
public final class SecretEnvProbe {

    private static final Path PROC_SELF_ENVIRON = Path.of("/proc/self/environ");
    private static final byte ENTRY_SEPARATOR = 0;
    private static final byte KEY_VALUE_SEPARATOR = (byte) '=';

    private SecretEnvProbe(

    ) {

    }

    /**
     * Reads a declared secret env value live as {@code char[]}.
     *
     * @param key the environment variable name (not secret material)
     * @return the value as a caller-owned {@code char[]} to wipe after
     *         use; an error {@link ProcessingResult} when the key is
     *         unset, empty, or the probe fails
     */
    public static ProcessingResult<char[]> fetchCharArray(
        String key
    ) {
        if (key == null || key.isEmpty())
            return ProcessingResult.error(LogStatus.ERROR, "Cannot read a secret environment variable because the key is null or empty.");

        byte[] environBytes = null;
        try {
            environBytes = Files.readAllBytes(PROC_SELF_ENVIRON);
        }
        catch (Exception procFailure) {
            // /proc/self/environ is Linux-only and may be absent or
            // blocked (non-Linux hosts, sandboxing, security manager):
            // the JVM env view is the sole remaining source
            return fetchFromGetenv(key);
        }

        try {
            // a READABLE proc environ is authoritative — parseEnvironBytes
            // returns the missing-key error on a miss; there is NO
            // getenv fallback on this path (r1 decision)
            return parseEnvironBytes(environBytes, key);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while reading the secret environment variable [" + key + "].", e);
        }
        finally {
            // wipe the raw environ block on EVERY path — it contains
            // every process env value, secrets included
            Arrays.fill(environBytes, (byte) 0);
        }
    }

    /**
     * Cheap live-source existence check for a declared secret env key —
     * parses entry boundaries only, never materializes the value.
     *
     * <p>Fails OPEN ({@code true}) only when BOTH the proc environ and
     * {@code getenv} are unreadable: the sole consumer is the env-edit
     * existence guard, and an explicit operator override via
     * {@code with()} is always safe to permit.
     *
     * @param key the environment variable name
     * @return {@code true} when the live source provides the key
     */
    public static boolean exists(
        String key
    ) {
        if (key == null || key.isEmpty())
            return false;

        byte[] environBytes = null;
        try {
            environBytes = Files.readAllBytes(PROC_SELF_ENVIRON);
            return existsInBytes(environBytes, key);
        }
        catch (Exception procFailure) {
            try {
                return System.getenv(key) != null;
            }
            catch (Exception getenvFailure) {
                return true;
            }
        }
        finally {
            if (environBytes != null)
                Arrays.fill(environBytes, (byte) 0);
        }
    }

    // package-private test seam: existence check over fixture environ
    // bytes — never materializes the value
    static boolean existsInBytes(
        byte[] environBytes,
        String key
    ) {
        return environBytes != null
            && key != null
            && !key.isEmpty()
            && locateEntryValueRange(environBytes, key.getBytes(StandardCharsets.UTF_8)) != null;
    }

    // package-private test seam: parses fixture environ bytes directly.
    // environBytes == null is treated as an empty environ (missing key).
    static ProcessingResult<char[]> parseEnvironBytes(
        byte[] environBytes,
        String key
    ) {
        if (key == null || key.isEmpty())
            return ProcessingResult.error(LogStatus.ERROR, "Cannot read a secret environment variable because the key is null or empty.");

        if (environBytes == null || environBytes.length == 0)
            return missingKeyError(key);

        int[] valueRange = locateEntryValueRange(environBytes, key.getBytes(StandardCharsets.UTF_8));
        if (valueRange == null)
            return missingKeyError(key);

        return decodeValue(environBytes, valueRange[0], valueRange[1], key);
    }

    // scans NUL-separated KEY=value entries; returns {valueStart,
    // valueEnd} of the FIRST matching entry or null. End-of-buffer
    // terminates the last entry even without a trailing NUL.
    private static int[] locateEntryValueRange(
        byte[] environBytes,
        byte[] keyBytes
    ) {
        int length = environBytes.length;
        int entryStart = 0;

        while (entryStart < length) {
            int entryEnd = entryStart;
            while (entryEnd < length && environBytes[entryEnd] != ENTRY_SEPARATOR)
                entryEnd++;

            int separator = indexOf(environBytes, KEY_VALUE_SEPARATOR, entryStart, entryEnd);
            // eq > entryStart requires a non-empty name; eq == -1 skips
            // malformed entries without '='
            if (separator > entryStart && rangeEquals(environBytes, entryStart, separator, keyBytes))
                return new int[] { separator + 1, entryEnd };

            // entryEnd == length (unterminated last entry) yields
            // entryStart > length and ends the scan
            entryStart = entryEnd + 1;
        }

        return null;
    }

    private static int indexOf(
        byte[] data,
        byte target,
        int from,
        int to
    ) {
        for (int i = from; i < to; i++) {
            if (data[i] == target)
                return i;
        }

        return -1;
    }

    private static boolean rangeEquals(
        byte[] data,
        int from,
        int to,
        byte[] expected
    ) {
        if (to - from != expected.length)
            return false;

        for (int i = 0; i < expected.length; i++) {
            if (data[from + i] != expected[i])
                return false;
        }

        return true;
    }

    // decodes [valueStart, valueEnd) UTF-8 bytes into a caller-owned
    // char[]; the staging CharBuffer is wiped, the exact result is not
    private static ProcessingResult<char[]> decodeValue(
        byte[] environBytes,
        int valueStart,
        int valueEnd,
        String key
    ) {
        int valueLength = valueEnd - valueStart;
        if (valueLength <= 0)
            return missingKeyError(key);

        try {
            // fresh decoder per call — CharsetDecoder is stateful and
            // not thread-safe; malformed input degrades to U+FFFD
            // rather than failing the whole probe
            CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPLACE)
                .onUnmappableCharacter(CodingErrorAction.REPLACE);

            CharBuffer staging = CharBuffer.allocate(valueLength);
            try {
                decoder.decode(ByteBuffer.wrap(environBytes, valueStart, valueLength), staging, true);
                decoder.flush(staging);
                staging.flip();

                char[] exact = new char[staging.remaining()];
                staging.get(exact);

                return ProcessingResult.success(LogStatus.INFO,
                    "Variable [" + key + "] was parsed successfully.", exact);
            }
            finally {
                // wipe the oversized staging buffer — it holds a copy of
                // the secret; the exact[] result is caller-owned
                Arrays.fill(staging.array(), '\0');
            }
        }
        catch (RuntimeException e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while decoding the secret environment variable [" + key + "].", e);
        }
    }

    // package-private test seam: procEnvironBytes != null simulates a
    // READABLE /proc/self/environ with exactly these bytes (the array is
    // wiped before returning, mirroring the real path); null delegates
    // to the real proc read / getenv fallback
    static ProcessingResult<char[]> fetchCharArray(
        String key,
        byte[] procEnvironBytes
    ) {
        if (procEnvironBytes == null)
            return fetchCharArray(key);

        try {
            return parseEnvironBytes(procEnvironBytes, key);
        }
        finally {
            Arrays.fill(procEnvironBytes, (byte) 0);
        }
    }

    // getenv fallback — ONLY reachable when /proc is unreadable; the
    // transient String is dereferenced immediately and never retained
    static ProcessingResult<char[]> fetchFromGetenv(
        String key
    ) {
        String value;
        try {
            value = System.getenv(key);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while reading the secret environment variable [" + key + "] from the process environment.", e);
        }

        if (value == null || value.isEmpty()) {
            value = null;
            return missingKeyError(key);
        }

        char[] chars = value.toCharArray();
        value = null;

        return ProcessingResult.success(LogStatus.INFO,
            "Variable [" + key + "] was parsed successfully.", chars);
    }

    private static ProcessingResult<char[]> missingKeyError(
        String key
    ) {
        return ProcessingResult.error(LogStatus.ERROR,
            "Variable [" + key + "] is null or empty; expected type is [char[]].");
    }
}
