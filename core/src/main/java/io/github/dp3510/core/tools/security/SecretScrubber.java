package io.github.dp3510.core.tools.security;
// java
import java.util.regex.Matcher;
import java.util.regex.Pattern;
// mvn
// core
// sdk
// own
import io.github.dp3510.core.tools.Output;

// quiet pure helper that removes credential-bearing fragments from free text
// before the text reaches logs or diagnostics. it reuses the Output
// sensitive-name heuristics for key detection and adds the header/URI forms
// those heuristics do not cover (Authorization schemes, Bearer, userinfo).
// matching is deliberately conservative: over-redaction of a value is
// acceptable, leaking a secret is not. matching runs in two phases — a
// bounded key+separator prefix scan, then a value extraction only for
// sensitive keys — so rejected pairs cost a bounded scan instead of a full
// value scan and dense non-sensitive k=v runs stay linear. remaining
// heuristic boundaries: secrets without a recognizable key name cannot be
// detected, bare "user:pass@host" without a scheme prefix (or with a
// scheme-charset prefix lacking a letter, like ".http://") is not touched,
// PEM blocks have no key=value form, percent-encoded keys other than
// %3D/%3A separators are not decoded, keys longer than 64 chars are not
// matched, a standalone auth-scheme word (for example Digest params
// without an Authorization-family key) redacts only its first token, and
// escaped quotes inside quoted values are not handled.
public class SecretScrubber {

    // VARIABLES
    private static final String REDACTED = "<redacted>";

    // key plus separator prefix of a key=value / key: value pair, including
    // quoted keys, JSON-style "key":" fragments and percent-encoded
    // separators. the lookbehind keeps match attempts at key-charset
    // boundaries (space excluded so "token=x password=y" still matches)
    // and the key class is bounded and possessive, so each attempt costs
    // at most 64 characters — rejected pairs never pay a value scan
    private static final Pattern PAIR_PREFIX_PATTERN = Pattern.compile(
        "(?<![A-Za-z0-9_.\\-])([\"']?[A-Za-z0-9_.\\- ]{1,64}+[\"']?\\s*(?:[:=]|%3[dD]|%3[aA])\\s*)"
    );

    // value alternatives evaluated only after the pair key proves
    // sensitive: terminated and unterminated quoted values (including
    // values with spaces), bracket/angle-wrapped values including
    // unterminated angle brackets, an optional auth-scheme prefix
    // (Bearer/Basic/Digest/...), then the plain token class
    private static final Pattern VALUE_PATTERN = Pattern.compile(
        "\"[^\"]*\"|'[^']*'|\"[^\"\\n]*|'[^'\\n]*|(?i:(?:bearer|basic|digest|ntlm|negotiate|token|aws4-hmac-sha256)[ \\t]+)?(?:[\\(\\[\\{<][^)\\]\\}>]*[)\\]\\}>]|<[^>\\n;\\)\\]\\}]*|[^\\s&;,\"'`<>|]+)"
    );

    // standalone auth-scheme fragments not attached to a key, for example
    // "Bearer <token>" or "Basic <base64>"; bare "token" is excluded because
    // it is too common in prose
    private static final Pattern AUTH_SCHEME_PATTERN = Pattern.compile(
        "(?i)(\\b(?:bearer|basic|digest|ntlm|negotiate|aws4-hmac-sha256)[ \\t]+)(?:\"[^\"]*\"|'[^']*'|[^\\s&;,\"'`<>|]+)"
    );

    // scheme://userinfo@host — the userinfo part may embed credentials; the
    // lookbehind keeps match attempts at scheme-charset boundaries so a
    // separator-free run costs one scan instead of one per position
    private static final Pattern USERINFO_PATTERN = Pattern.compile(
        "(?i)(?<![a-z0-9+.\\-])([a-z][a-z0-9+.\\-]*://)[^\\s/@]+@"
    );

    // cheap conservative pre-check (lifecycle-hardening c-06): every
    // pattern below requires at least one of these trigger characters
    // (pair separators ':'/'='/percent-encoded %3D/%3A, URI userinfo
    // "://", '@' kept as a safety margin) or one of the auth-scheme
    // keywords — a text containing none of them can never match, so
    // scrub() returns it unchanged without paying the regex passes.
    // over-inclusion is safe (a false positive only costs one scrub
    // pass); a false negative would leak, so the keyword set mirrors
    // AUTH_SCHEME_PATTERN exactly
    private static final String[] AUTH_SCHEME_KEYWORDS = {
        "bearer", "basic", "digest", "ntlm", "negotiate", "aws4-hmac-sha256"
    };

    public static boolean mightContainSecret(
        String text
    ) {
        if (text == null || text.isEmpty())
            return false;

        for (int i = 0; i < text.length(); i++) {
            char current = text.charAt(i);
            if (current == ':' || current == '=' || current == '@' || current == '%')
                return true;
        }

        return containsAuthSchemeKeyword(text);
    }

    private static boolean containsAuthSchemeKeyword(
        String text
    ) {
        for (int i = 0; i < text.length(); i++) {
            for (int k = 0; k < AUTH_SCHEME_KEYWORDS.length; k++) {
                if (text.regionMatches(true, i, AUTH_SCHEME_KEYWORDS[k], 0, AUTH_SCHEME_KEYWORDS[k].length()))
                    return true;
            }
        }

        return false;
    }

    public static String scrub(
        String text
    ) {
        try {
            if (text == null || text.isEmpty())
                return text;

            // fast path: no trigger character and no auth-scheme keyword
            // means none of the three patterns can match — return the
            // SAME instance so callers can compare by reference and
            // skip the allocation entirely (hot log/capture path)
            if (!mightContainSecret(text))
                return text;

            String scrubbed = scrubKeyValuePairs(text);
            scrubbed = scrubAuthSchemes(scrubbed);
            scrubbed = scrubUriUserInfo(scrubbed);

            return scrubbed;
        }
        catch (Exception e) {
            return "<message sanitization failed>";
        }
    }

    private static String scrubKeyValuePairs(
        String text
    ) {
        Matcher pairMatcher = PAIR_PREFIX_PATTERN.matcher(text);
        StringBuilder result = new StringBuilder();
        int copiedUntil = 0;
        int searchFrom = 0;

        while (searchFrom <= text.length()) {
            if (!pairMatcher.find(searchFrom))
                break;

            int matchStart = pairMatcher.start();
            int valueStart = pairMatcher.end();
            String key = fetchKeyName(pairMatcher.group(1));

            if (!isSensitiveKey(key)) {
                // a rejected prefix may still contain a nested sensitive
                // pair (for example "Error: token=abc" or "a=token%3Dx"),
                // so rescan from just after the match start
                searchFrom = matchStart + 1;
                continue;
            }

            result.append(text, copiedUntil, matchStart);
            result.append(pairMatcher.group(1)).append(REDACTED);

            if (isAuthFamilyKey(key)) {
                // auth headers carry scheme plus a credential run that may
                // itself contain spaces, quotes and commas (Digest params),
                // so the whole run up to a hard boundary is masked
                copiedUntil = fetchAuthValueEnd(text, valueStart);
            }
            else {
                copiedUntil = fetchValueEnd(text, valueStart);
            }

            searchFrom = copiedUntil;
        }

        result.append(text, copiedUntil, text.length());
        return result.toString();
    }

    private static int fetchValueEnd(
        String text,
        int valueStart
    ) {
        if (valueStart >= text.length())
            return valueStart;

        Matcher valueMatcher = VALUE_PATTERN.matcher(text);
        valueMatcher.region(valueStart, text.length());
        if (valueMatcher.lookingAt())
            return valueMatcher.end();

        return valueStart;
    }

    private static int fetchAuthValueEnd(
        String text,
        int valueStart
    ) {
        int valueEnd = valueStart;
        while (valueEnd < text.length()) {
            char current = text.charAt(valueEnd);
            if (current == '\n' || current == '\r' || current == ';' ||
                current == ')' || current == ']' || current == '}')
                break;

            valueEnd++;
        }

        return valueEnd;
    }

    private static String scrubAuthSchemes(
        String text
    ) {
        return AUTH_SCHEME_PATTERN.matcher(text).replaceAll("$1" + REDACTED);
    }

    private static String scrubUriUserInfo(
        String text
    ) {
        return USERINFO_PATTERN.matcher(text).replaceAll("$1" + REDACTED + "@");
    }

    private static boolean isSensitiveKey(
        String key
    ) {
        if (key == null || key.isEmpty())
            return false;

        if (Output.isSensitiveName(key))
            return true;

        String compactKey = compactKey(key);
        if (compactKey.endsWith("count"))
            return false;

        return compactKey.contains("authorization") ||
            compactKey.contains("authentication") ||
            compactKey.contains("authenticate") ||
            compactKey.contains("bearer") ||
            compactKey.contains("passwd") ||
            compactKey.contains("passphrase") ||
            compactKey.contains("session") ||
            compactKey.contains("cookie") ||
            compactKey.contains("jwt") ||
            compactKey.contains("csrf") ||
            compactKey.contains("ssn") ||
            compactKey.endsWith("auth");
    }

    private static boolean isAuthFamilyKey(
        String key
    ) {
        if (key == null || key.isEmpty())
            return false;

        String compactKey = compactKey(key);
        return compactKey.contains("authorization") ||
            compactKey.contains("authentication") ||
            compactKey.contains("authenticate") ||
            compactKey.endsWith("auth");
    }

    private static String compactKey(
        String key
    ) {
        return key.toLowerCase()
            .replace("_", "").replace("-", "").replace(".", "").replace(" ", "");
    }

    private static String fetchKeyName(
        String pairPrefix
    ) {
        int separatorIndex = -1;
        for (int i = 0; i < pairPrefix.length(); i++) {
            char current = pairPrefix.charAt(i);
            if (current == ':' || current == '=') {
                separatorIndex = i;
                break;
            }

            if (current == '%' && i + 2 < pairPrefix.length() &&
                pairPrefix.charAt(i + 1) == '3' &&
                (pairPrefix.charAt(i + 2) == 'd' || pairPrefix.charAt(i + 2) == 'D' ||
                    pairPrefix.charAt(i + 2) == 'a' || pairPrefix.charAt(i + 2) == 'A')) {
                separatorIndex = i;
                break;
            }
        }

        if (separatorIndex < 0)
            return "";

        String key = pairPrefix.substring(0, separatorIndex).trim();
        if (key.length() >= 2) {
            char first = key.charAt(0);
            char last = key.charAt(key.length() - 1);
            if ((first == '"' && last == '"') || (first == '\'' && last == '\''))
                key = key.substring(1, key.length() - 1);
        }

        return key;
    }
}
