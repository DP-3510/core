package io.github.dp3510.core.tools.adapters;
// java
import java.util.ArrayList;
import java.util.List;
// mvn
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.ObjectMapper;
// own
import io.github.dp3510.core.interfaces.environment.RemoteSecretEntry;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// secret-zero s1: streaming parser for the Vault [/data/data] secrets
// object. Secret VALUES are copied out of the parser's text buffer
// (getStringCharacters/getStringOffset/getStringLength — the Jackson 3
// successors of the deprecated getText* accessors) into fresh
// caller-owned char[] — never through JsonNode/asString(), so no String
// copy of secret material is ever materialized. Field NAMES are read via
// currentName(): they are configuration identifiers (KEY_STORE_PWD, ...),
// not secret values, and are the only Strings this parser produces.
//
// The returned list is bounded: at most MAX_SECRET_ENTRIES scalar entries
// with values of at most MAX_SECRET_VALUE_CHARS chars each; exceeding a
// cap fails fast with a static-message error after wiping everything
// parsed so far. A missing [/data/data] node yields a SUCCESS result
// with NULL data — distinct from a present-but-empty object (empty
// list) — mirroring the legacy .at("/data/data") MissingNode semantics
// the loader relies on.
final class VaultSecretEntriesParser {

    // response-shape caps — the Vault secrets document is small; these
    // are safety bounds, not tunables (the body itself is already capped
    // upstream by the sender's response-body budget)
    static final int MAX_SECRET_ENTRIES = 128;
    static final int MAX_SECRET_VALUE_CHARS = 4096;

    private VaultSecretEntriesParser() {
    }

    static ProcessingResult<List<RemoteSecretEntry>> parseSecretEntries(
        ObjectMapper objectMapper,
        byte[] body
    ) {
        List<RemoteSecretEntry> entries = new ArrayList<>();
        JsonParser parser = null;

        try {
            parser = objectMapper.createParser(body);

            // mirror .at("/data/data"): root object -> "data" object ->
            // "data" object holding the secret fields
            if (parser.nextToken() != JsonToken.START_OBJECT)
                return absentNodeResult();

            while (true) {
                JsonToken token = parser.nextToken();

                if (token == null || token == JsonToken.END_OBJECT)
                    return absentNodeResult();

                if (token != JsonToken.PROPERTY_NAME)
                    throw new IllegalStateException("Unexpected token while reading the Vault response root object.");

                boolean isDataField = "data".equals(parser.currentName());
                JsonToken valueToken = parser.nextToken();

                if (!isDataField || valueToken != JsonToken.START_OBJECT) {
                    // non-matching field or non-object "data" value —
                    // skip the whole value and keep scanning
                    parser.skipChildren();
                    continue;
                }

                // inside the "data" wrapper object: locate the inner
                // "data" secrets object
                while (true) {
                    token = parser.nextToken();

                    if (token == null || token == JsonToken.END_OBJECT)
                        return absentNodeResult();

                    if (token != JsonToken.PROPERTY_NAME)
                        throw new IllegalStateException("Unexpected token while reading the Vault data node.");

                    boolean isInnerDataField = "data".equals(parser.currentName());
                    JsonToken innerValueToken = parser.nextToken();

                    if (!isInnerDataField) {
                        parser.skipChildren();
                        continue;
                    }

                    if (innerValueToken != JsonToken.START_OBJECT) {
                        parser.skipChildren();
                        return absentNodeResult();
                    }

                    collectSecretEntries(parser, entries);

                    return ProcessingResult.success(
                        LogStatus.MESSAGE,
                        "Secrets were fetched successfully.",
                        entries
                    );
                }
            }
        }
        catch (EntriesCapException capExceeded) {
            wipeEntries(entries);
            // the cap messages are static literals — safe to surface
            // verbatim, unlike parser exceptions which can embed
            // document fragments
            return ProcessingResult.error(LogStatus.ERROR, capExceeded.getMessage());
        }
        catch (Exception e) {
            wipeEntries(entries);
            // parser exceptions can embed document fragments — emit the
            // exception class name only, never e.getMessage() content or
            // the throwable itself into the result
            return ProcessingResult.error(
                LogStatus.EXCEPTION,
                "Exception while parsing the Vault response [" + e.getClass().getSimpleName() + "]."
            );
        }
        finally {
            if (parser != null) {
                try {
                    parser.close();
                }
                catch (Exception ignored) {
                    // close failures carry no secret material worth reporting
                }
            }
        }
    }

    // walks the secrets object: every PROPERTY_NAME is a secret key
    // (a configuration identifier — safe as String), every scalar value
    // is copied from the parser's text buffer into a fresh char[] owned
    // by the new RemoteSecretEntry; container values are skipped because
    // they cannot carry the scalar secrets this contract transports
    private static void collectSecretEntries(
        JsonParser parser,
        List<RemoteSecretEntry> entries
    ) throws JacksonException {
        while (true) {
            JsonToken token = parser.nextToken();

            if (token == null || token == JsonToken.END_OBJECT)
                return;

            if (token != JsonToken.PROPERTY_NAME)
                throw new IllegalStateException("Unexpected token while reading Vault secret entries.");

            String key = parser.currentName();
            JsonToken valueToken = parser.nextToken();

            if (valueToken == null)
                return;

            if (valueToken == JsonToken.START_OBJECT || valueToken == JsonToken.START_ARRAY) {
                parser.skipChildren();
                continue;
            }

            // null/structural/embedded tokens carry no scalar text —
            // skip them (the loader reports the required key as
            // missing, matching the legacy asString() empty-value
            // rejection)
            if (valueToken == JsonToken.VALUE_NULL
                || valueToken == JsonToken.VALUE_EMBEDDED_OBJECT
                || valueToken == JsonToken.END_OBJECT
                || valueToken == JsonToken.END_ARRAY
                || valueToken == JsonToken.PROPERTY_NAME)
                continue;

            int valueLength = parser.getStringLength();
            if (valueLength > MAX_SECRET_VALUE_CHARS)
                throw new EntriesCapException("Cannot parse the Vault response because a secret value exceeds [" + MAX_SECRET_VALUE_CHARS + "] characters.");

            if (entries.size() >= MAX_SECRET_ENTRIES)
                throw new EntriesCapException("Cannot parse the Vault response because it contains more than [" + MAX_SECRET_ENTRIES + "] secret entries.");

            // copy the parser's text buffer into a fresh caller-owned
            // char[] — the parser's internal array is NEVER retained
            // (getString* is the non-deprecated Jackson 3 successor of
            // getTextCharacters/getTextLength/getTextOffset)
            char[] text = parser.getStringCharacters();
            int offset = parser.getStringOffset();
            char[] secret = new char[valueLength];
            System.arraycopy(text, offset, secret, 0, valueLength);

            entries.add(new RemoteSecretEntry(key, secret));
        }
    }

    private static ProcessingResult<List<RemoteSecretEntry>> absentNodeResult() {
        // [/data/data] absent — mirrors the legacy MissingNode result:
        // success with NULL data so callers distinguish "node absent"
        // from "node present but empty" (empty list)
        return ProcessingResult.<List<RemoteSecretEntry>>success(
            LogStatus.MESSAGE,
            "Secrets were fetched successfully.",
            null
        );
    }

    private static void wipeEntries(
        List<RemoteSecretEntry> entries
    ) {
        for (RemoteSecretEntry entry : entries)
            entry.wipe();
        entries.clear();
    }

    // cap violations carry their own static message — safe to surface
    // verbatim (unlike parser exceptions, which can embed document text)
    private static final class EntriesCapException extends RuntimeException {

        private static final long serialVersionUID = 1L;

        EntriesCapException(
            String message
        ) {
            super(message);
        }
    }
}
