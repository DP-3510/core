package io.github.dp3510.core.tools;
// java
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.time.temporal.Temporal;
import java.time.temporal.TemporalAmount;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
// own
import io.github.dp3510.core.tools.security.Sensitive;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.tools.AnsiText;
import io.github.dp3510.core.terminal.tools.ConsoleControllerModule;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class Output {

    // VARIABLES
    private static final int DEFAULT_MAX_DEPTH = 6;
    private static final int DEFAULT_MAX_ITEMS = 100;
    private static final int DEFAULT_MAX_TEXT_LENGTH = 500;
    private static final int TABLE_MAX_COLUMN_LENGTH = 60;

    private static final String DEFAULT_VARIABLE_NAME = "value";
    private static final String DEFAULT_SECTION_NAME = "Output";
    private static final String INDENT_STEP = "\t";

    public enum OutputStatus {
        LOADED("\u001B[32m"),
        ACTIVE("\u001B[32m"),
        FALLBACK("\u001B[31m"),
        FAILED("\u001B[31m"),
        MISSING("\u001B[31m"),
        DISABLED("\u001B[33m"),
        INACTIVE("\u001B[33m"),
        SKIPPED("\u001B[33m"),
        UNKNOWN("\u001B[90m");

        private static final String RESET = "\u001B[0m";
        private final String color;

        OutputStatus(
            String color
        ) {
            this.color = color;
        }

        public String getColoredText() {
            return color + "[" + name() + "]" + RESET;
        }
    }

    // CONSTRUCTORS
    private Output(

    ) {

    }

    // IMPL
    public static void print(
        Object value
    ) {
        print(DEFAULT_VARIABLE_NAME, value);
    }

    public static void print(
        String variableName,
        Object value
    ) {
        try {
            LogOutputModule.getInstance().printCommandOutput(format(variableName, value) + "\n");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing variable output.", e);
        }
    }

    public static void printSection(
        String sectionName,
        Object value
    ) {
        printSection(null, sectionName, value);
    }

    /**
     * Layer-aware variant of {@link #printSection(String, Object)}: a
     * {@code null}/blank {@code layerId} opts out of title styling (plain
     * output, byte-identical to the non-layer overload); a resolved id
     * styles the {@code === title ===} via {@link LayerOutput} — see
     * {@link #formatSection(String, String, Object)} for the contract.
     *
     * @param layerId the resolved layer id; may be null (plain-title opt-out)
     * @param sectionName the section title
     * @param value the section payload
     */
    public static void printSection(
        String layerId,
        String sectionName,
        Object value
    ) {
        try {
            LogOutputModule.getInstance().printCommandOutput(formatSection(layerId, sectionName, value));
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing section output.", e);
        }
    }

    public static void printTable(
        String title,
        ArrayList<String> headers,
        ArrayList<ArrayList<String>> rows
    ) {
        printTable(null, title, headers, rows);
    }

    /**
     * Layer-aware variant of {@link #printTable(String, ArrayList, ArrayList)}:
     * same {@code null}/blank opt-out contract as
     * {@link #printSection(String, String, Object)} — only the
     * {@code === title ===} header is decorated.
     *
     * @param layerId the resolved layer id; may be null (plain-title opt-out)
     * @param title the table title
     * @param headers the column headers
     * @param rows the table rows
     */
    public static void printTable(
        String layerId,
        String title,
        ArrayList<String> headers,
        ArrayList<ArrayList<String>> rows
    ) {
        printTable(layerId, title, headers, rows, true);
    }

    public static void printTable(
        String title,
        ArrayList<String> headers,
        ArrayList<ArrayList<String>> rows,
        boolean redactSensitiveCells
    ) {
        printTable(null, title, headers, rows, redactSensitiveCells);
    }

    /**
     * Layer-aware variant of
     * {@link #printTable(String, ArrayList, ArrayList, boolean)}: same
     * {@code null}/blank opt-out contract as
     * {@link #printSection(String, String, Object)} — only the
     * {@code === title ===} header is decorated.
     *
     * @param layerId the resolved layer id; may be null (plain-title opt-out)
     * @param title the table title
     * @param headers the column headers
     * @param rows the table rows
     * @param redactSensitiveCells whether cell redaction applies
     */
    public static void printTable(
        String layerId,
        String title,
        ArrayList<String> headers,
        ArrayList<ArrayList<String>> rows,
        boolean redactSensitiveCells
    ) {
        try {
            LogOutputModule.getInstance().printCommandOutput(formatTable(layerId, title, headers, rows, redactSensitiveCells));
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing table output.", e);
        }
    }

    // OTHER
    public static String format(
        Object value
    ) {
        return format(DEFAULT_VARIABLE_NAME, value);
    }

    public static String format(
        String variableName,
        Object value
    ) {
        return format(variableName, value, DEFAULT_MAX_DEPTH, DEFAULT_MAX_ITEMS, DEFAULT_MAX_TEXT_LENGTH);
    }

    public static String format(
        String variableName,
        Object value,
        int maxDepth,
        int maxItems,
        int maxTextLength
    ) {
        try {
            OutputLimits outputLimits = new OutputLimits(maxDepth, maxItems, maxTextLength);
            String normalizedVariableName = normalizeVariableName(variableName);

            StringBuilder sb = new StringBuilder();
            IdentityHashMap<Object, Boolean> activeReferences = new IdentityHashMap<>();

            appendVariable(sb, normalizedVariableName, value, 0, 0, activeReferences, outputLimits, normalizedVariableName.length(), false);
            removeLastLineBreak(sb);

            return sb.toString();
        }
        catch (Exception e) {
            return "Cannot format variable [" + variableName + "] because exception [" + e.getClass().getSimpleName() + "] occurred.";
        }
    }

    public static String formatSection(
        String sectionName,
        Object value
    ) {
        return formatSection(null, sectionName, value);
    }

    /**
     * Layer-aware variant of {@link #formatSection(String, Object)}:
     * {@code layerId} {@code null}/blank opts out of title styling
     * (byte-identical plain output); a resolved id decorates ONLY the
     * {@code === title ===} through the shared
     * {@link #formatSectionHeader(String, String)} path —
     * resolved-but-unconfigured ids take {@link LayerOutput}'s
     * unclaimed/auto-palette style, and
     * {@code TERMINAL_OUTPUT_STYLING_ENABLED=false} renders plain.
     *
     * @param layerId the resolved layer id; may be null (plain-title opt-out)
     * @param sectionName the section title
     * @param value the section payload
     * @return the formatted section text
     */
    public static String formatSection(
        String layerId,
        String sectionName,
        Object value
    ) {
        return formatSection(layerId, sectionName, value, DEFAULT_MAX_DEPTH, DEFAULT_MAX_ITEMS, DEFAULT_MAX_TEXT_LENGTH);
    }

    public static String formatSection(
        String sectionName,
        Object value,
        int maxDepth,
        int maxItems,
        int maxTextLength
    ) {
        return formatSection(null, sectionName, value, maxDepth, maxItems, maxTextLength);
    }

    /**
     * Layer-aware variant of
     * {@link #formatSection(String, Object, int, int, int)}: same
     * {@code null}/blank opt-out contract as
     * {@link #formatSection(String, String, Object)} — only the
     * {@code === title ===} header is decorated.
     *
     * @param layerId the resolved layer id; may be null (plain-title opt-out)
     * @param sectionName the section title
     * @param value the section payload
     * @param maxDepth maximum container nesting depth
     * @param maxItems maximum items per container
     * @param maxTextLength maximum rendered text length
     * @return the formatted section text
     */
    public static String formatSection(
        String layerId,
        String sectionName,
        Object value,
        int maxDepth,
        int maxItems,
        int maxTextLength
    ) {
        try {
            OutputLimits outputLimits = new OutputLimits(maxDepth, maxItems, maxTextLength);
            String normalizedSectionName = normalizeSectionName(sectionName);

            StringBuilder sb = new StringBuilder();
            sb.append(formatSectionHeader(layerId, sectionName));

            if (isSensitiveName(normalizedSectionName)) {
                sb.append("<redacted>\n");
                return sb.toString();
            }

            if (isSimpleValue(value)) {
                sb.append(formatScalar(value, outputLimits)).append("\n");
                return sb.toString();
            }

            IdentityHashMap<Object, Boolean> activeReferences = new IdentityHashMap<>();
            activeReferences.put(value, true);

            try {
                appendContainerContent(sb, value, 0, 0, activeReferences, outputLimits, true, true);
            }
            finally {
                activeReferences.remove(value);
            }

            return sb.toString();
        }
        catch (Exception e) {
            return "\n=== " + normalizeSectionName(sectionName) + " ===\n\nCannot format the section because exception [" + e.getClass().getSimpleName() + "] occurred.\n";
        }
    }

    /**
     * THE single decorated-title path (plan/layer-colored-output
     * sections/renderer-changes.md): normalizes FIRST
     * ({@code escapeText} flattens any raw ESC in caller input), THEN
     * applies the layer style — styling before normalization would be
     * destroyed by {@code escapeText}. {@code layerId} {@code null}/blank
     * is the caller opt-out &rarr; plain title; a resolved id goes through
     * {@link LayerOutput#applyStyle} (unclaimed/auto-palette per the style
     * precedence; {@code TERMINAL_OUTPUT_STYLING_ENABLED=false} passes the
     * normalized title through unchanged).
     * {@link #formatSection(String, String, Object)} and the
     * {@code formatTable} layer variants delegate their header block here;
     * failure paths keep the PLAIN normalized title (no styling on error
     * text). The {@code '='} ruler is measured by VISIBLE width so SGR
     * sequences never shift the columns.
     *
     * @param layerId the resolved layer id; may be null (plain-title opt-out)
     * @param sectionName the section/table title
     * @return the decorated header block including surrounding newlines
     */
    public static String formatSectionHeader(
        String layerId,
        String sectionName
    ) {
        try {
            String normalizedSectionName = normalizeSectionName(sectionName);
            String styledSectionName = (layerId == null || layerId.isBlank())
                ? normalizedSectionName
                : LayerOutput.applyStyle(layerId, normalizedSectionName);

            return "\n=== " + styledSectionName + " " + fetchSectionLine(styledSectionName) + "\n\n";
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while formatting the section header.", e);
            return "\n=== " + normalizeSectionName(sectionName) + " ===\n\n";
        }
    }

    // strict bordered table: every rendered row has identical visible width,
    // column width is the max visible cell length capped by
    // TABLE_MAX_COLUMN_LENGTH, long cells are truncated with '~'
    public static String formatTable(
        String title,
        ArrayList<String> headers,
        ArrayList<ArrayList<String>> rows
    ) {
        return formatTable(null, title, headers, rows);
    }

    /**
     * Layer-aware variant of {@link #formatTable(String, ArrayList, ArrayList)}:
     * same {@code null}/blank opt-out contract as
     * {@link #formatSection(String, String, Object)} — only the
     * {@code === title ===} header is decorated.
     *
     * @param layerId the resolved layer id; may be null (plain-title opt-out)
     * @param title the table title
     * @param headers the column headers
     * @param rows the table rows
     * @return the formatted table text
     */
    public static String formatTable(
        String layerId,
        String title,
        ArrayList<String> headers,
        ArrayList<ArrayList<String>> rows
    ) {
        return formatTable(layerId, title, headers, rows, true);
    }

    // redactSensitiveCells=false leaves cell redaction to the caller, which
    // is required when a column legitimately holds sensitive-looking names
    // (for example the NAME column of the variables table)
    public static String formatTable(
        String title,
        ArrayList<String> headers,
        ArrayList<ArrayList<String>> rows,
        boolean redactSensitiveCells
    ) {
        return formatTable(null, title, headers, rows, redactSensitiveCells);
    }

    /**
     * Layer-aware variant of
     * {@link #formatTable(String, ArrayList, ArrayList, boolean)}: same
     * {@code null}/blank opt-out contract as
     * {@link #formatSection(String, String, Object)} — only the
     * {@code === title ===} header is decorated.
     *
     * @param layerId the resolved layer id; may be null (plain-title opt-out)
     * @param title the table title
     * @param headers the column headers
     * @param rows the table rows
     * @param redactSensitiveCells whether cell redaction applies
     * @return the formatted table text
     */
    public static String formatTable(
        String layerId,
        String title,
        ArrayList<String> headers,
        ArrayList<ArrayList<String>> rows,
        boolean redactSensitiveCells
    ) {
        try {
            StringBuilder sb = new StringBuilder();
            sb.append(formatSectionHeader(layerId, title));

            if (headers == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [headers] is null.");
                sb.append("Cannot format the table because headers are null.\n");
                return sb.toString();
            }

            if (rows == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [rows] is null.");
                rows = new ArrayList<>();
            }

            // format header cells and detect the widest row
            ArrayList<String> formattedHeaders = new ArrayList<>();
            for (int j = 0; j < headers.size(); j++) {
                formattedHeaders.add(formatTableCell(headers.get(j), redactSensitiveCells));
            }

            int columnCount = headers.size();
            ArrayList<ArrayList<String>> formattedRows = new ArrayList<>();
            for (int i = 0; i < rows.size(); i++) {
                ArrayList<String> sourceRow = rows.get(i);
                int rowSize = sourceRow == null ? 0 : sourceRow.size();

                if (rowSize > columnCount)
                    columnCount = rowSize;

                ArrayList<String> formattedRow = new ArrayList<>();
                for (int j = 0; j < rowSize; j++) {
                    formattedRow.add(formatTableCell(sourceRow.get(j), redactSensitiveCells));
                }

                formattedRows.add(formattedRow);
            }

            if (columnCount < 1) {
                sb.append("<empty>\n");
                return sb.toString();
            }

            // column widths from visible lengths of headers and cells
            int[] columnWidths = new int[columnCount];
            for (int j = 0; j < columnCount; j++) {
                int columnWidth = 0;

                if (j < formattedHeaders.size()) {
                    int headerWidth = AnsiText.fetchVisibleLength(formattedHeaders.get(j));
                    if (headerWidth > columnWidth)
                        columnWidth = headerWidth;
                }

                for (int i = 0; i < formattedRows.size(); i++) {
                    ArrayList<String> formattedRow = formattedRows.get(i);
                    if (j >= formattedRow.size())
                        continue;

                    int cellWidth = AnsiText.fetchVisibleLength(formattedRow.get(j));
                    if (cellWidth > columnWidth)
                        columnWidth = cellWidth;
                }

                columnWidths[j] = columnWidth;
            }

            // WIDTH CAP — a table wider than the detected console
            // wraps mid-row in real terminals and reads as broken
            // columns; shrink the widest columns (never below their
            // header/floor width) until the row fits, then re-truncate
            // every cell to its final width so the strict invariant
            // survives the shrink. No console probe (headless, tests,
            // terminal not started) means no cap — the historical
            // uncapped layout is preserved honestly
            int widthCap = resolveConsoleWidthCap();

            if (widthCap > 0) {
                fitColumnWidthsToCap(columnWidths, formattedHeaders,
                    widthCap);
                refitCellsToWidths(formattedHeaders, columnWidths);

                for (int i = 0; i < formattedRows.size(); i++)
                    refitCellsToWidths(formattedRows.get(i), columnWidths);
            }

            // header, separator, rows
            appendTableRow(sb, formattedHeaders, columnCount, columnWidths);
            appendTableSeparator(sb, columnWidths);

            for (int i = 0; i < formattedRows.size(); i++) {
                appendTableRow(sb, formattedRows.get(i), columnCount, columnWidths);
            }

            return sb.toString();
        }
        catch (Exception e) {
            return "\n=== " + normalizeSectionName(title) + " ===\n\nCannot format the table because exception [" + e.getClass().getSimpleName() + "] occurred.\n";
        }
    }

    // TOOLS
    private static void appendVariable(
        StringBuilder sb,
        String variableName,
        Object value,
        int level,
        int depth,
        IdentityHashMap<Object, Boolean> activeReferences,
        OutputLimits outputLimits,
        int nameWidth,
        boolean strictSection
    ) {
        String normalizedVariableName = normalizeVariableName(variableName);

        if (value instanceof OutputStatus) {
            appendModuleStatus(sb, normalizedVariableName, (OutputStatus) value, level, nameWidth);
            return;
        }

        if (isSensitiveName(normalizedVariableName) && !(strictSection && value instanceof Map)) {
            appendName(sb, normalizedVariableName, level, nameWidth);
            sb.append("<redacted>\n");
            return;
        }

        if (isSimpleValue(value)) {
            appendName(sb, normalizedVariableName, level, nameWidth);
            sb.append(formatScalar(value, outputLimits)).append("\n");
            return;
        }

        if (strictSection && isEmptyContainer(value)) {
            appendName(sb, normalizedVariableName, level, nameWidth);
            sb.append("<empty>\n");
            return;
        }

        if (depth >= outputLimits.MAX_DEPTH) {
            appendName(sb, normalizedVariableName, level, nameWidth);
            sb.append("<max depth reached [").append(buildTypeDescription(value)).append("]>\n");
            return;
        }

        if (activeReferences.containsKey(value)) {
            appendName(sb, normalizedVariableName, level, nameWidth);
            sb.append("<circular reference [").append(buildTypeDescription(value)).append("]>\n");
            return;
        }

        if (strictSection)
            appendSectionBlockName(sb, normalizedVariableName, level);
        else {
            appendName(sb, normalizedVariableName, level, nameWidth);
            sb.append("[").append(buildTypeHeader(value)).append("]\n");
        }

        activeReferences.put(value, true);
        try {
            appendContainerContent(sb, value, level + 1, depth + 1, activeReferences, outputLimits, false, strictSection);
        }
        finally {
            activeReferences.remove(value);
        }
    }

    private static void appendContainerContent(
        StringBuilder sb,
        Object value,
        int level,
        int depth,
        IdentityHashMap<Object, Boolean> activeReferences,
        OutputLimits outputLimits,
        boolean sectionRoot,
        boolean strictSection
    ) {
        ArrayList<OutputEntry> entries = new ArrayList<>();
        int totalSize = -1;
        boolean hasMoreElements = false;

        if (value.getClass().isArray()) {
            totalSize = Array.getLength(value);
            int itemCount = Math.min(totalSize, outputLimits.MAX_ITEMS);

            for (int i = 0; i < itemCount; i++) {
                Object item;
                try {
                    item = Array.get(value, i);
                }
                catch (Exception e) {
                    item = "<inaccessible>";
                }

                entries.add(new OutputEntry("[" + i + "]", item));
            }
        }
        else if (value instanceof Map) {
            Map<?, ?> map = (Map<?, ?>) value;
            totalSize = map.size();

            Iterator<? extends Map.Entry<?, ?>> iterator = map.entrySet().iterator();
            int index = 0;
            while (iterator.hasNext() && index < outputLimits.MAX_ITEMS) {
                Map.Entry<?, ?> entry = iterator.next();
                entries.add(new OutputEntry(formatMapKey(entry.getKey(), outputLimits), isSensitiveName(String.valueOf(entry.getKey())) && !(entry.getValue() instanceof Map) ? "<redacted>" : entry.getValue()));
                index++;
            }
        }
        else if (value instanceof Iterable) {
            Iterable<?> iterable = (Iterable<?>) value;
            if (value instanceof Collection)
                totalSize = ((Collection<?>) value).size();

            Iterator<?> iterator = iterable.iterator();
            int index = 0;
            while (iterator.hasNext() && index < outputLimits.MAX_ITEMS) {
                entries.add(new OutputEntry("[" + index + "]", iterator.next()));
                index++;
            }

            hasMoreElements = iterator.hasNext();
        }
        else {
            ArrayList<OutputEntry> objectEntries = fetchObjectEntries(value);
            totalSize = objectEntries.size();
            int itemCount = Math.min(totalSize, outputLimits.MAX_ITEMS);

            for (int i = 0; i < itemCount; i++) {
                entries.add(objectEntries.get(i));
            }
        }

        if (entries.size() < 1) {
            if (sectionRoot || strictSection) {
                appendIndent(sb, level);
                sb.append("<empty>\n");
            }
            return;
        }

        appendEntries(sb, entries, level, depth, activeReferences, outputLimits, sectionRoot, strictSection);

        if (totalSize > entries.size()) {
            appendIndent(sb, level);
            sb.append("... ").append(totalSize - entries.size()).append(" more elements\n");
        }
        else if (hasMoreElements) {
            appendIndent(sb, level);
            sb.append("... more elements\n");
        }
    }

    private static void appendEntries(
        StringBuilder sb,
        ArrayList<OutputEntry> entries,
        int level,
        int depth,
        IdentityHashMap<Object, Boolean> activeReferences,
        OutputLimits outputLimits,
        boolean separateComplexEntries,
        boolean strictSection
    ) {
        int nameWidth = 0;
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).name.length() > nameWidth)
                nameWidth = entries.get(i).name.length();
        }

        for (int i = 0; i < entries.size(); i++) {
            OutputEntry entry = entries.get(i);
            try {
                appendVariable(sb, entry.name, entry.value, level, depth, activeReferences, outputLimits, nameWidth, strictSection);
            }
            catch (Exception e) {
                appendName(sb, entry.name, level, nameWidth);
                sb.append("<unprintable value>\n");
            }

            if (separateComplexEntries && !isSimpleValue(entry.value) && i + 1 < entries.size())
                sb.append("\n");
        }
    }


    /**
     * Name-keyword heuristic for secret redaction (SEC-B1): returns
     * {@code true} when the variable/field name contains a recognized
     * secret keyword (password, pwd, token, secret, credential(s),
     * privatekey, apikey, accesskey — camelCase/snake_case/kebab aware).
     *
     * <p><b>Known limitation (documented, accepted):</b> this is a NAME
     * heuristic only — a secret VALUE stored under a name without a
     * keyword (e.g. {@code "foo"}, {@code "value1"}, positional args)
     * prints VERBATIM. Consumers that print potentially secret material
     * MUST name secret-bearing variables/fields with a keyword from the
     * list above (or annotate fields with {@code @Sensitive}) — there is
     * no value-based detection. Names ending in {@code count} are
     * deliberately exempt (counters are never secrets).
     *
     * @param value the candidate variable/field/section name
     * @return {@code true} when the name looks secret-bearing
     */
    public static boolean isSensitiveName(
        String value
    ) {
        if (value == null)
            return false;

        String compactName = value.toLowerCase().replace("_", "").replace("-", "").replace(".", "");
        if (compactName.endsWith("count"))
            return false;

        if (!value.contains(" ") && !value.contains("\t")) {
            return compactName.contains("password") ||
                compactName.contains("pwd") ||
                compactName.contains("token") ||
                compactName.contains("secret") ||
                compactName.contains("credential") ||
                compactName.contains("privatekey") ||
                compactName.contains("apikey") ||
                compactName.contains("accesskey");
        }

        String spacedName = value.replaceAll("([a-z])([A-Z])", "$1 $2").toLowerCase();
        String[] tokens = spacedName.split("[^a-z0-9]+");

        for (int i = 0; i < tokens.length; i++) {
            if (tokens[i].equals("password") ||
                tokens[i].equals("pwd") ||
                tokens[i].equals("token") ||
                tokens[i].equals("secret") ||
                tokens[i].equals("credential") ||
                tokens[i].equals("credentials") ||
                tokens[i].equals("apikey") ||
                tokens[i].equals("accesskey") ||
                tokens[i].equals("privatekey")
            ) {
                return true;
            }

            if (i + 1 < tokens.length && tokens[i + 1].equals("key")) {
                if (tokens[i].equals("private") || tokens[i].equals("api") || tokens[i].equals("access"))
                    return true;
            }
        }

        return false;
    }

    private static boolean isSensitiveField(
        Field field
    ) {
        return field.isAnnotationPresent(Sensitive.class) || isSensitiveName(field.getName());
    }

    private static ArrayList<OutputEntry> fetchObjectEntries(
        Object value
    ) {
        ArrayList<OutputEntry> entries = new ArrayList<>();
        Class<?> currentClass = value.getClass();

        while (currentClass != null && currentClass != Object.class) {
            Field[] fields = currentClass.getDeclaredFields();

            for (int i = 0; i < fields.length; i++) {
                Field field = fields[i];

                if (field.isSynthetic())
                    continue;
                if (Modifier.isStatic(field.getModifiers()))
                    continue;

                if (isSensitiveField(field)) {
                    entries.add(new OutputEntry(field.getName(), "<redacted>"));
                    continue;
                }

                try {
                    boolean accessible = field.canAccess(value);
                    if (!accessible)
                        accessible = field.trySetAccessible();

                    if (!accessible) {
                        entries.add(new OutputEntry(field.getName(), "<inaccessible>"));
                        continue;
                    }

                    entries.add(new OutputEntry(field.getName(), field.get(value)));
                }
                catch (Exception e) {
                    entries.add(new OutputEntry(field.getName(), "<inaccessible>"));
                }
            }

            currentClass = currentClass.getSuperclass();
        }

        return entries;
    }

    private static boolean isEmptyContainer(
        Object value
    ) {
        if (value == null)
            return false;
        if (value.getClass().isArray())
            return Array.getLength(value) == 0;
        if (value instanceof Map)
            return ((Map<?, ?>) value).isEmpty();
        if (value instanceof Collection)
            return ((Collection<?>) value).isEmpty();

        return false;
    }

    private static boolean isSimpleValue(
        Object value
    ) {
        if (value == null)
            return true;

        if (value.getClass().isArray())
            return false;
        if (value instanceof Map)
            return false;
        if (value instanceof Iterable)
            return false;

        if (value instanceof CharSequence ||
            value instanceof Character ||
            value instanceof Number ||
            value instanceof Boolean ||
            value instanceof Enum ||
            value instanceof Class ||
            value instanceof Date ||
            value instanceof Temporal ||
            value instanceof TemporalAmount ||
            value instanceof UUID
        ) {
            return true;
        }

        Package objectPackage = value.getClass().getPackage();
        if (objectPackage == null)
            return false;

        String packageName = objectPackage.getName();
        if (packageName.startsWith("java.") ||
            packageName.startsWith("javax.") ||
            packageName.startsWith("jdk.")
        ) {
            return true;
        }

        return false;
    }

    private static String formatScalar(
        Object value,
        OutputLimits outputLimits
    ) {
        try {
            if (value == null)
                return "null";
            if (value instanceof OutputStatus)
                return ((OutputStatus) value).getColoredText();

            String text;
            if (value instanceof BigDecimal)
                text = ((BigDecimal) value).toPlainString();
            else if (value instanceof Enum)
                text = ((Enum<?>) value).name();
            else if (value instanceof Class)
                text = ((Class<?>) value).getSimpleName();
            else
                text = String.valueOf(value);

            if (text == null)
                return "null";
            if (text.isEmpty())
                return "<empty>";

            int originalLength = text.length();
            boolean wasTruncated = false;
            if (text.length() > outputLimits.MAX_TEXT_LENGTH) {
                int endIndex = outputLimits.MAX_TEXT_LENGTH;
                if (endIndex > 0 && endIndex < text.length() && Character.isHighSurrogate(text.charAt(endIndex - 1)))
                    endIndex--;

                text = text.substring(0, endIndex);
                wasTruncated = true;
            }

            String escapedText = escapeText(text);
            if (wasTruncated)
                return escapedText + "... <truncated, length=" + originalLength + ">";

            return escapedText;
        }
        catch (Exception e) {
            return "<unprintable value>";
        }
    }

    private static String formatMapKey(
        Object key,
        OutputLimits outputLimits
    ) {
        if (key == null)
            return "null";

        return formatScalar(key, outputLimits);
    }

    private static String buildTypeHeader(
        Object value
    ) {
        String typeDescription = buildTypeDescription(value);

        if (value.getClass().isArray())
            return typeDescription + " size=" + Array.getLength(value);
        if (value instanceof Map)
            return typeDescription + " size=" + ((Map<?, ?>) value).size();
        if (value instanceof Collection)
            return typeDescription + " size=" + ((Collection<?>) value).size();

        return typeDescription;
    }

    private static String buildTypeDescription(
        Object value
    ) {
        Class<?> valueClass = value.getClass();

        if (valueClass.isArray()) {
            Class<?> componentType = valueClass.getComponentType();
            return componentType.getSimpleName() + "[]";
        }

        if (value instanceof Map)
            return "Map";
        if (value instanceof List)
            return "List";
        if (value instanceof Set)
            return "Set";
        if (value instanceof Collection)
            return "Collection";
        if (value instanceof Iterable)
            return "Iterable";

        String simpleName = valueClass.getSimpleName();
        if (simpleName == null || simpleName.isEmpty())
            return valueClass.getName();

        return simpleName;
    }

    private static String normalizeVariableName(
        String variableName
    ) {
        if (variableName == null || variableName.isEmpty())
            return DEFAULT_VARIABLE_NAME;

        return escapeText(variableName);
    }

    // dedicated table cell formatter: keeps well-formed ANSI SGR
    // sequences intact so colored cells keep working, flattens EVERY
    // remaining control character (line breaks, tabs, stray escapes —
    // anything that would break the fixed-width column math or the
    // terminal's column accounting) into a plain space, redacts
    // sensitive-looking raw values and truncates to
    // TABLE_MAX_COLUMN_LENGTH
    private static String formatTableCell(
        String cell,
        boolean redactSensitiveCells
    ) {
        if (cell == null || cell.isEmpty())
            return " ";

        if (redactSensitiveCells && isSensitiveName(cell))
            return "<redacted>";

        StringBuilder cellBuilder = new StringBuilder();
        for (int i = 0; i < cell.length(); i++) {
            char currentChar = cell.charAt(i);

            if (currentChar == 27) {
                // ESC opens an ANSI sequence ONLY when it begins a
                // well-formed SGR sequence (ESC '[' <params> 'm') —
                // the same zero-width shape AnsiText measures. A
                // stray ESC or a non-SGR sequence would corrupt both
                // the width math and the terminal, so it flattens
                // to a space like any other control character
                int sequenceEnd = fetchSgrSequenceEnd(cell, i);
                if (sequenceEnd > i) {
                    cellBuilder.append(cell, i, sequenceEnd);
                    i = sequenceEnd - 1;
                    continue;
                }

                cellBuilder.append(' ');
                continue;
            }

            if (Character.isISOControl(currentChar))
                cellBuilder.append(' ');
            else
                cellBuilder.append(currentChar);
        }

        String flattenedCell = cellBuilder.toString();
        if (flattenedCell.isEmpty())
            return " ";

        String formattedCell = flattenedCell;
        if (AnsiText.fetchVisibleLength(formattedCell) > TABLE_MAX_COLUMN_LENGTH)
            formattedCell = AnsiText.truncate(formattedCell, TABLE_MAX_COLUMN_LENGTH, '~');

        // a cell that still carries SGR state must close it inside the
        // cell itself — a well-formed sequence is deliberately preserved
        // (colored cells keep working), but env-var VALUES can arrive as
        // raw SGR text (for example gnome-terminal's LESS_TERMCAP_*
        // entries) with no reset, which would leave the terminal pen in
        // bold+green for the padding spaces, the column separators and
        // every following row. The reset is zero-width so the column
        // math is unaffected; plain cells keep their exact bytes
        if (formattedCell.indexOf(27) >= 0)
            formattedCell += AnsiText.RESET;

        return formattedCell;
    }

    // end index (exclusive) of the SGR sequence starting at escIndex
    // — ESC '[' <param bytes> 'm' — or -1 when the escape does not
    // form one. Param bytes are the CSI parameter/intermediate range
    // (0x30-0x3F plus the 0x20-0x2F intermediates); the final byte
    // MUST be 'm' so the preserved sequence is exactly the shape
    // AnsiText.fetchVisibleLength/truncate treat as zero-width.
    private static int fetchSgrSequenceEnd(
        String cell,
        int escIndex
    ) {
        int cursor = escIndex + 1;
        if (cursor >= cell.length() || cell.charAt(cursor) != '[')
            return -1;

        cursor++;
        while (cursor < cell.length()) {
            char currentChar = cell.charAt(cursor);

            if (currentChar == 'm')
                return cursor + 1;

            if (currentChar < 0x20 || currentChar > 0x3F)
                return -1;

            cursor++;
        }

        return -1;
    }

    private static void appendTableRow(
        StringBuilder sb,
        ArrayList<String> cells,
        int columnCount,
        int[] columnWidths
    ) {
        sb.append('|');

        for (int j = 0; j < columnCount; j++) {
            String cell = j < cells.size() ? cells.get(j) : " ";
            sb.append(' ').append(AnsiText.padRight(cell, columnWidths[j])).append(" |");
        }

        sb.append('\n');
    }

    private static void appendTableSeparator(
        StringBuilder sb,
        int[] columnWidths
    ) {
        sb.append('|');

        for (int j = 0; j < columnWidths.length; j++) {
            sb.append(AnsiText.repeatChars('-', columnWidths[j] + 2)).append('|');
        }

        sb.append('\n');
    }

    // resolved console width in columns, or 0 when no live probe
    // exists (headless, terminal not started, probe failure) — the
    // width cap is skipped honestly in that case
    private static int resolveConsoleWidthCap() {
        try {
            TerminalModule terminal = ModuleManager.getTerminal();
            if (terminal == null)
                return 0;

            ConsoleControllerModule consoleController =
                terminal.fetchConsoleController();
            if (consoleController == null)
                return 0;

            int width = consoleController.fetchTerminalWidth();
            return width > 0 ? width : 0;
        }
        catch (Exception e) {
            return 0;
        }
    }

    // a column never shrinks below its header's visible length nor
    // below this floor — data-only columns keep a readable minimum
    private static int fetchColumnFloor(
        int j,
        ArrayList<String> headers
    ) {
        int floor = 4;

        if (headers != null && j < headers.size()) {
            int headerWidth = AnsiText.fetchVisibleLength(headers.get(j));
            if (headerWidth > floor)
                floor = headerWidth;
        }

        return floor;
    }

    // total visible width of one rendered row: '|' + per column
    // (' ' + width + ' |')
    private static int fetchTableRowWidth(int[] columnWidths) {
        int width = 1;

        for (int j = 0; j < columnWidths.length; j++)
            width += columnWidths[j] + 3;

        return width;
    }

    // shrink the widest columns one visible cell at a time until the
    // row fits the cap; columns at their floor are skipped, and when
    // every column sits at the floor the row honestly overflows
    // rather than collapsing unreadably
    private static void fitColumnWidthsToCap(
        int[] columnWidths,
        ArrayList<String> headers,
        int widthCap
    ) {
        while (fetchTableRowWidth(columnWidths) > widthCap) {
            int widestIndex = -1;
            int widestWidth = 0;

            for (int j = 0; j < columnWidths.length; j++) {
                if (columnWidths[j] <= fetchColumnFloor(j, headers))
                    continue;

                if (columnWidths[j] > widestWidth) {
                    widestWidth = columnWidths[j];
                    widestIndex = j;
                }
            }

            if (widestIndex < 0)
                return;

            columnWidths[widestIndex]--;
        }
    }

    // re-truncate every cell whose visible length exceeds its final
    // column width — padRight alone cannot shrink an over-long cell,
    // so the strict row invariant would break without this pass
    private static void refitCellsToWidths(
        ArrayList<String> cells,
        int[] columnWidths
    ) {
        if (cells == null)
            return;

        for (int j = 0; j < cells.size() && j < columnWidths.length; j++) {
            String cell = cells.get(j);
            if (AnsiText.fetchVisibleLength(cell) > columnWidths[j])
                cells.set(j, AnsiText.truncate(cell, columnWidths[j], '~'));
        }
    }

    private static String normalizeSectionName(
        String sectionName
    ) {
        if (sectionName == null || sectionName.isEmpty())
            return DEFAULT_SECTION_NAME;

        return escapeText(sectionName);
    }

    private static String escapeText(
        String text
    ) {
        StringBuilder sb = new StringBuilder();

        for (int i = 0; i < text.length(); i++) {
            char currentChar = text.charAt(i);

            if (currentChar == '\n') {
                sb.append("\\n");
            }
            else if (currentChar == '\r') {
                sb.append("\\r");
            }
            else if (currentChar == '\t') {
                sb.append("\\t");
            }
            else if (currentChar == '\b') {
                sb.append("\\b");
            }
            else if (currentChar == '\f') {
                sb.append("\\f");
            }
            else if (Character.isISOControl(currentChar)) {
                sb.append(String.format("\\u%04x", (int) currentChar));
            }
            else {
                sb.append(currentChar);
            }
        }

        return sb.toString();
    }

    private static String fetchSectionLine(
        String sectionName
    ) {
        int targetLength = 72;
        // VISIBLE length, not raw length: a styled title carries SGR
        // sequences that occupy zero terminal columns — raw length()
        // would under-pad the '=' ruler. Plain (normalized) titles can
        // never contain ESC (escapeText flattens it), so this is
        // byte-identical for every pre-existing caller.
        int currentLength = 5 + AnsiText.fetchVisibleLength(sectionName);
        StringBuilder sb = new StringBuilder();

        int lineLength = targetLength - currentLength;
        if (lineLength < 3)
            lineLength = 3;

        for (int i = 0; i < lineLength; i++) {
            sb.append('=');
        }

        return sb.toString();
    }

    private static void appendSectionBlockName(
        StringBuilder sb,
        String variableName,
        int level
    ) {
        appendIndent(sb, level);
        sb.append("[").append(variableName).append("]\n");
    }

    private static void appendModuleStatus(
        StringBuilder sb,
        String moduleName,
        OutputStatus status,
        int level,
        int nameWidth
    ) {
        appendIndent(sb, level);
        sb.append("[").append(moduleName).append("]");
        appendPaddingToWidth(sb, moduleName.length() + 2, nameWidth + 2);
        sb.append(" => ").append(status.getColoredText()).append("\n");
    }

    private static void appendName(
        StringBuilder sb,
        String variableName,
        int level,
        int nameWidth
    ) {
        appendIndent(sb, level);
        sb.append(variableName);
        appendPaddingToWidth(sb, variableName.length(), nameWidth);
        sb.append(": ");
    }

    private static void appendPaddingToWidth(
        StringBuilder sb,
        int contentWidth,
        int targetWidth
    ) {
        int paddingLength = targetWidth - contentWidth;
        for (int i = 0; i < paddingLength; i++) {
            sb.append(' ');
        }
    }

    private static void appendIndent(
        StringBuilder sb,
        int level
    ) {
        for (int i = 0; i < level; i++) {
            sb.append(INDENT_STEP);
        }
    }

    private static void removeLastLineBreak(
        StringBuilder sb
    ) {
        if (sb.length() < 1)
            return;

        if (sb.charAt(sb.length() - 1) == '\n')
            sb.setLength(sb.length() - 1);
    }

    private static class OutputLimits {

        // VARIABLES
        private final int MAX_DEPTH;
        private final int MAX_ITEMS;
        private final int MAX_TEXT_LENGTH;

        // CONSTRUCTORS
        public OutputLimits(
            int maxDepth,
            int maxItems,
            int maxTextLength
        ) {
            if (maxDepth > 0)
                this.MAX_DEPTH = maxDepth;
            else
                this.MAX_DEPTH = DEFAULT_MAX_DEPTH;

            if (maxItems > 0)
                this.MAX_ITEMS = maxItems;
            else
                this.MAX_ITEMS = DEFAULT_MAX_ITEMS;

            if (maxTextLength > 0)
                this.MAX_TEXT_LENGTH = maxTextLength;
            else
                this.MAX_TEXT_LENGTH = DEFAULT_MAX_TEXT_LENGTH;
        }
    }

    private static class OutputEntry {

        // VARIABLES
        private final String name;
        private final Object value;

        // CONSTRUCTORS
        public OutputEntry(
            String name,
            Object value
        ) {
            this.name = name;
            this.value = value;
        }
    }
}
