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
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class Output {

    // VARIABLES
    private static final int DEFAULT_MAX_DEPTH = 6;
    private static final int DEFAULT_MAX_ITEMS = 100;
    private static final int DEFAULT_MAX_TEXT_LENGTH = 500;

    private static final String DEFAULT_VARIABLE_NAME = "value";
    private static final String DEFAULT_SECTION_NAME = "Output";
    private static final String INDENT_STEP = "  ";

    // CONSTRUCTORS
    private Output(

    ) {

    }

    // WRITE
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
            System.out.println(format(variableName, value));
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing variable output.", e);
        }
    }

    public static void printSection(
        String sectionName,
        Object value
    ) {
        try {
            System.out.print(formatSection(sectionName, value));
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing section output.", e);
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

            appendVariable(sb, normalizedVariableName, value, 0, 0, activeReferences, outputLimits, normalizedVariableName.length());
            removeLastLineBreak(sb);

            return sb.toString();
        }
        catch (Exception e) {
            return "Cannot format variable [" + variableName + "], exception [" + e.getClass().getSimpleName() + "].";
        }
    }

    public static String formatSection(
        String sectionName,
        Object value
    ) {
        return formatSection(sectionName, value, DEFAULT_MAX_DEPTH, DEFAULT_MAX_ITEMS, DEFAULT_MAX_TEXT_LENGTH);
    }

    public static String formatSection(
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
            sb.append("\n=== ").append(normalizedSectionName).append(" ===\n\n");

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
                appendContainerContent(sb, value, 0, 0, activeReferences, outputLimits, true);
            }
            finally {
                activeReferences.remove(value);
            }

            return sb.toString();
        }
        catch (Exception e) {
            return "\n=== " + normalizeSectionName(sectionName) + " ===\n\nCannot format section, exception [" + e.getClass().getSimpleName() + "].\n";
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
        int nameWidth
    ) {
        String normalizedVariableName = normalizeVariableName(variableName);

        if (isSensitiveName(normalizedVariableName)) {
            appendName(sb, normalizedVariableName, level, nameWidth);
            sb.append("<redacted>\n");
            return;
        }

        if (isSimpleValue(value)) {
            appendName(sb, normalizedVariableName, level, nameWidth);
            sb.append(formatScalar(value, outputLimits)).append("\n");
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

        appendName(sb, normalizedVariableName, level, nameWidth);
        sb.append("[").append(buildTypeHeader(value)).append("]\n");

        activeReferences.put(value, true);
        try {
            appendContainerContent(sb, value, level + 1, depth + 1, activeReferences, outputLimits, false);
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
        boolean sectionRoot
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
                entries.add(new OutputEntry(formatMapKey(entry.getKey(), outputLimits), isSensitiveName(String.valueOf(entry.getKey())) ? "<redacted>" : entry.getValue()));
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
            if (sectionRoot) {
                appendIndent(sb, level);
                sb.append("<empty>\n");
            }
            return;
        }

        appendEntries(sb, entries, level, depth, activeReferences, outputLimits, sectionRoot);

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
        boolean separateComplexEntries
    ) {
        int nameWidth = 0;
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).name.length() > nameWidth)
                nameWidth = entries.get(i).name.length();
        }

        for (int i = 0; i < entries.size(); i++) {
            OutputEntry entry = entries.get(i);
            try {
                appendVariable(sb, entry.name, entry.value, level, depth, activeReferences, outputLimits, nameWidth);
            }
            catch (Exception e) {
                appendName(sb, entry.name, level, nameWidth);
                sb.append("<unprintable value>\n");
            }

            if (separateComplexEntries && !isSimpleValue(entry.value) && i + 1 < entries.size())
                sb.append("\n");
        }
    }


    private static boolean isSensitiveName(
        String value
    ) {
        if (value == null)
            return false;

        String name = value.toLowerCase().replace("_", "").replace("-", "").replace(".", "");
        return name.contains("password") ||
            name.contains("pwd") ||
            name.contains("token") ||
            name.contains("secret") ||
            name.contains("credential") ||
            name.contains("privatekey") ||
            name.contains("apikey") ||
            name.contains("accesskey");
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

    private static void appendName(
        StringBuilder sb,
        String variableName,
        int level,
        int nameWidth
    ) {
        appendIndent(sb, level);
        sb.append(variableName);

        int paddingLength = nameWidth - variableName.length();
        for (int i = 0; i < paddingLength; i++) {
            sb.append(' ');
        }

        sb.append(": ");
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
