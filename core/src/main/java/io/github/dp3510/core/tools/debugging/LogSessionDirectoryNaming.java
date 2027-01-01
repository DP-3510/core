package io.github.dp3510.core.tools.debugging;
// java
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
// mvn
// core
// sdk
// own

// single owner of the log-session directory naming rules shared by
// FileLoggingControllerModule (creation, interrupted-run recovery, finish
// rename) and LogAuditTargetResolverModule (audit target resolution):
//   level 1  <base>/<app-session>/        app-session = <slug>-<yyyy.MM.dd>-<runIndex>
//   level 2  current-run[-N] -> [!]yyyy.MM.dd-NN   (date-session lifecycle)
// level-1 names are free-form, so they are recognized by EXCLUSION: any
// directory name that is neither an active nor an archived date-session name
public final class LogSessionDirectoryNaming {

    // VARIABLES
    public static final String ACTIVE_RUN_FOLDER_NAME = "current-run";
    public static final String LEGACY_RUN_FOLDER_NAME = "<run>";
    public static final String APP_SESSION_FALLBACK_SLUG = "app";
    public static final String ARCHIVED_DATE_SESSION_INTERRUPTED_PREFIX = "!";
    public static final DateTimeFormatter DATE_SESSION_DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy.MM.dd");
    public static final DateTimeFormatter APP_SESSION_TIMESTAMP_FORMATTER = DateTimeFormatter.ofPattern("yyyy.MM.dd-HHmmss");

    // CONSTRUCTORS
    private LogSessionDirectoryNaming(

    ) {

    }

    // VALIDATORS
    // level-2 in-progress date-session names: current-run/current-run-N plus
    // the legacy <run>/<run>-N names so pre-rename interrupted runs stay recognized
    public static boolean isActiveDateSessionName(
        String directoryName
    ) {
        return isFolderNameWithCollisionIndex(directoryName, ACTIVE_RUN_FOLDER_NAME)
            || isFolderNameWithCollisionIndex(directoryName, LEGACY_RUN_FOLDER_NAME);
    }

    // level-2 finalized date-session names: [!]yyyy.MM.dd-NN with a canonical index
    public static boolean isArchivedDateSessionName(
        String directoryName
    ) {
        if (directoryName == null || directoryName.isEmpty())
            return false;

        String name = directoryName;

        // abnormal (interrupted) runs are archived under a leading '!'
        if (name.startsWith(ARCHIVED_DATE_SESSION_INTERRUPTED_PREFIX))
            name = name.substring(1);

        int separatorIndex = name.lastIndexOf('-');
        if (separatorIndex <= 0 || separatorIndex == name.length() - 1)
            return false;

        String datePart = name.substring(0, separatorIndex);
        String indexPart = name.substring(separatorIndex + 1);

        if (!isValidArchivedDate(datePart))
            return false;

        return isCanonicalArchivedIndex(indexPart);
    }

    // any level-2 date-session name, active or archived
    public static boolean isDateSessionDirectoryName(
        String directoryName
    ) {
        return isActiveDateSessionName(directoryName) || isArchivedDateSessionName(directoryName);
    }

    // level-1 app-session names are free-form <slug>-<timestamp>; exclusion is
    // sufficient and robust because a valid date-session name can never carry
    // the app-session suffix shape
    public static boolean isAppSessionDirectoryName(
        String directoryName
    ) {
        if (directoryName == null || directoryName.isEmpty())
            return false;

        return !isDateSessionDirectoryName(directoryName);
    }

    // active-run collision suffixes are -2, -3, ... (never -1, never zero-padded)
    public static boolean isActiveRunCollisionIndex(
        String collisionIndex
    ) {
        if (!containsOnlyDigits(collisionIndex))
            return false;
        if (collisionIndex.length() > 1 && collisionIndex.startsWith("0"))
            return false;

        try {
            return Integer.parseInt(collisionIndex) >= 2;
        }
        catch (NumberFormatException e) {
            return false;
        }
    }

    // archived indexes are formatted by formatRunIndex: values below 10 get a
    // leading zero ("01".."09"), larger values are plain
    public static boolean isCanonicalArchivedIndex(
        String indexPart
    ) {
        return parseCanonicalArchivedIndex(indexPart) > 0;
    }

    // TOOLS
    public static int parseCanonicalArchivedIndex(
        String indexPart
    ) {
        if (!containsOnlyDigits(indexPart))
            return 0;

        try {
            int runIndex = Integer.parseInt(indexPart);
            if (runIndex < 1 || !formatRunIndex(runIndex).equals(indexPart))
                return 0;

            return runIndex;
        }
        catch (NumberFormatException e) {
            return 0;
        }
    }

    public static String formatRunIndex(
        int runIndex
    ) {
        if (runIndex < 10)
            return "0" + runIndex;

        return Integer.toString(runIndex);
    }

    // builds the finalized level-2 name yyyy.MM.dd-NN or !yyyy.MM.dd-NN
    public static String formatArchivedDateSessionName(
        String startDate,
        int runIndex,
        boolean interrupted
    ) {
        String abnormalPrefix = interrupted ? ARCHIVED_DATE_SESSION_INTERRUPTED_PREFIX : "";
        return abnormalPrefix + startDate + "-" + formatRunIndex(runIndex);
    }

    // APP_NAME -> level-1 slug: lowercase [a-z0-9._-], every other char becomes
    // '-', runs collapse to one '-', edges are trimmed; null/empty/"not-set" or
    // an all-invalid name falls back to "app"
    public static String sanitizeAppSessionSlug(
        String appName
    ) {
        return sanitizeSlug(appName, APP_SESSION_FALLBACK_SLUG);
    }

    // generic slug rules shared by every session directory/file naming owner:
    // same charset and collapsing as sanitizeAppSessionSlug, but the caller
    // chooses the fallback (task slugs fall back to "task", not "app")
    public static String sanitizeSlug(
        String value,
        String fallbackSlug
    ) {
        String effectiveFallback = fallbackSlug;
        if (effectiveFallback == null || effectiveFallback.isEmpty())
            effectiveFallback = APP_SESSION_FALLBACK_SLUG;

        if (value == null || value.isEmpty() || "not-set".equals(value))
            return effectiveFallback;

        StringBuilder slug = new StringBuilder(value.length());
        boolean lastWasSeparator = true;

        for (int i = 0; i < value.length(); i++) {
            char lower = toLowerCaseAscii(value.charAt(i));

            // '-' and every invalid char act as one separator: runs collapse
            // into a single '-' and never appear at the slug edges
            if (isAppSessionSlugWordChar(lower)) {
                slug.append(lower);
                lastWasSeparator = false;
            }
            else if (!lastWasSeparator) {
                slug.append('-');
                lastWasSeparator = true;
            }
        }

        // a trailing separator run leaves a dangling '-'
        if (slug.length() > 0 && slug.charAt(slug.length() - 1) == '-')
            slug.setLength(slug.length() - 1);

        if (slug.length() == 0)
            return effectiveFallback;

        return slug.toString();
    }

    // level-1 directory name: <slug>-<yyyy.MM.dd>-<runIndex> — runIndex is
    // the per-date run counter the caller derives from a base-directory
    // scan (0-based, plain digits, never padded); pre-index legacy names
    // <slug>-<yyyy.MM.dd-HHmmss> stay recognizable through
    // APP_SESSION_TIMESTAMP_FORMATTER but are never produced anymore
    public static String formatAppSessionDirectoryName(
        String appName,
        ZonedDateTime timestamp,
        int runIndex
    ) {
        return sanitizeAppSessionSlug(appName) + "-" + DATE_SESSION_DATE_FORMATTER.format(timestamp) + "-" + runIndex;
    }

    // extracts the per-date run index from a level-1 name
    // <slug>-<yyyy.MM.dd>-<index>; returns -1 when the name does not carry
    // that exact shape. A trailing 6-digit suffix that forms a valid
    // HHmmss is a legacy timestamp name, never an index — without this
    // exclusion app-2026.01.15-143052 would read as run index 143052
    public static int parseAppSessionRunIndex(
        String directoryName,
        String appSessionSlug,
        String runDate
    ) {
        if (directoryName == null || appSessionSlug == null || runDate == null)
            return -1;

        String prefix = appSessionSlug + "-" + runDate + "-";
        if (!directoryName.startsWith(prefix))
            return -1;

        String indexPart = directoryName.substring(prefix.length());
        if (!containsOnlyDigits(indexPart) || isLegacyAppSessionTimeSuffix(indexPart))
            return -1;

        try {
            return Integer.parseInt(indexPart);
        }
        catch (NumberFormatException e) {
            return -1;
        }
    }

    // next free per-date run index over a base-directory listing: max
    // existing index + 1, or 0 when the date has no indexed runs yet.
    // Legacy timestamp names and foreign entries are ignored
    public static int nextAppSessionRunIndex(
        Iterable<String> directoryNames,
        String appSessionSlug,
        String runDate
    ) {
        int maxIndex = -1;

        for (String directoryName : directoryNames) {
            int index = parseAppSessionRunIndex(directoryName, appSessionSlug, runDate);
            if (index > maxIndex)
                maxIndex = index;
        }

        return maxIndex + 1;
    }

    // right-anchored index-name check: -<yyyy.MM.dd>-<digits> at the end
    // of a directory name with a valid date. The slug boundary is unknown
    // (slugs contain dashes), so the date+index tail is validated from the
    // right; legacy timestamp names also satisfy the shape but consumers
    // try the timestamp parse first, so the order disambiguates them
    public static boolean hasAppSessionIndexSuffix(
        String directoryName
    ) {
        if (directoryName == null)
            return false;

        int indexDash = directoryName.lastIndexOf('-');
        if (indexDash <= 0 || indexDash == directoryName.length() - 1)
            return false;

        if (!containsOnlyDigits(directoryName.substring(indexDash + 1)))
            return false;

        int dateDash = directoryName.lastIndexOf('-', indexDash - 1);
        if (dateDash <= 0)
            return false;

        String datePart = directoryName.substring(dateDash + 1, indexDash);
        if (datePart.length() != 10)
            return false;

        try {
            LocalDate.parse(datePart, DATE_SESSION_DATE_FORMATTER);
            return true;
        }
        catch (DateTimeParseException e) {
            return false;
        }
    }

    // exactly-6-digit suffixes that form a valid HHmmss mark a legacy
    // <slug>-<yyyy.MM.dd-HHmmss> timestamp name; indexed run names never
    // reach 6 digits in practice (that would take 100000 runs in one day),
    // and even then only an invalid-time 6-digit value could be an index
    private static boolean isLegacyAppSessionTimeSuffix(
        String digits
    ) {
        if (digits.length() != 6)
            return false;

        int hour = (digits.charAt(0) - '0') * 10 + (digits.charAt(1) - '0');
        int minute = (digits.charAt(2) - '0') * 10 + (digits.charAt(3) - '0');
        int second = (digits.charAt(4) - '0') * 10 + (digits.charAt(5) - '0');

        return hour <= 23 && minute <= 59 && second <= 59;
    }

    private static boolean isFolderNameWithCollisionIndex(
        String directoryName,
        String folderName
    ) {
        if (directoryName == null)
            return false;
        if (folderName.equals(directoryName))
            return true;

        String collisionPrefix = folderName + "-";
        if (!directoryName.startsWith(collisionPrefix))
            return false;

        String collisionIndex = directoryName.substring(collisionPrefix.length());
        return isActiveRunCollisionIndex(collisionIndex);
    }

    private static boolean isValidArchivedDate(
        String datePart
    ) {
        try {
            LocalDate.parse(datePart, DATE_SESSION_DATE_FORMATTER);
            return true;
        }
        catch (DateTimeParseException e) {
            return false;
        }
    }

    private static boolean isAppSessionSlugWordChar(
        char c
    ) {
        return (c >= 'a' && c <= 'z')
            || (c >= '0' && c <= '9')
            || c == '.'
            || c == '_';
    }

    private static char toLowerCaseAscii(
        char c
    ) {
        if (c >= 'A' && c <= 'Z')
            return (char) (c + ('a' - 'A'));

        return c;
    }

    private static boolean containsOnlyDigits(
        String value
    ) {
        if (value == null || value.isEmpty())
            return false;

        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) < '0' || value.charAt(i) > '9')
                return false;
        }

        return true;
    }
}
