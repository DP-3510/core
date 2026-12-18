package io.github.dp3510.core.tools;
// java
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class Parse {
    // CHARS
    public static ProcessingResult<String> toString(String varName, String varValue) {
        ProcessingResult<String> result;
        try {
            if (varName == null || varName.isEmpty()) {
                result = ProcessingResult.error(LogStatus.ERROR, "Cannot parse data because the variable name is null or empty.");
                return result;
            }
            if (varValue == null || varValue.isEmpty()) {
                result = ProcessingResult.error(LogStatus.ERROR, "Variable [" + varName + "] is null or empty; expected type is [String].");
                return result;
            }

            result = ProcessingResult.success(LogStatus.INFO, "Variable [" + varName + "] was parsed successfully.", varValue);
            return result;
        }
        catch (Exception e) {
            result = ProcessingResult.error(LogStatus.EXCEPTION, "Exception while parsing data to [String] type.", e);
            return result;
        }
    }

    public static ProcessingResult<char[]> toCharArray(String varName, String varValue) {
        ProcessingResult<char[]> result;
        try {
            if (varName == null || varName.isEmpty()) {
                result = ProcessingResult.error(LogStatus.ERROR, "Cannot parse data because the variable name is null or empty.");
                return result;
            }
            if (varValue == null || varValue.isEmpty()) {
                result =
                ProcessingResult.error(LogStatus.ERROR, "Variable [" + varName + "] is null or empty; expected type is [char[]].");
                return result;
            }
            
            result = ProcessingResult.success(LogStatus.INFO, "Variable [" + varName + "] was parsed successfully.", varValue.toCharArray());
            return result;
        }
        catch (Exception e) {
            result = ProcessingResult.error(LogStatus.EXCEPTION, "Exception while parsing data to [char[]] type.", e);
            return result;
        }
    }

    // NUMS
    public static ProcessingResult<Integer> toInt(String varName, String varValue) {
        ProcessingResult<Integer> result;
        try {
            if (varName == null || varName.isEmpty()) {
                result = ProcessingResult.error(LogStatus.ERROR, "Cannot parse data because the variable name is null or empty.");
                return result;
            }
            if (varValue == null || varValue.isEmpty()) {
                result = 
                ProcessingResult.error(LogStatus.ERROR, "Variable [" + varName + "] is null or empty; expected type is [Integer].");
                return result;
            }

            result = ProcessingResult.success(LogStatus.INFO, "Variable [" + varName + "] was parsed successfully.", Integer.parseInt(varValue));
            return result;
        }
        catch (NumberFormatException e) {
            result = ProcessingResult.error(LogStatus.EXCEPTION, "Exception while parsing data to [Integer].", e);
            return result;
        }
    }

    public static ProcessingResult<Integer> toPort(String varName, String varValue) {
        ProcessingResult<Integer> result;
        try {
            ProcessingResult<Integer> parseResult = toInt(varName, varValue);
            if (!parseResult.getSuccess()) {
                result = ProcessingResult.error(parseResult.getLogStatus(), parseResult.getMessage());
                return result;
            }
            if (parseResult.getData() < 1 || parseResult.getData() > 65535) {
                result = ProcessingResult.error(LogStatus.ERROR, "Variable [" + varName + "] is outside the valid port range [1-65535].");
                return result;
            }
    
            result = ProcessingResult.success(LogStatus.INFO, "Variable [" + varName + "] was parsed successfully.", parseResult.getData());
            return result;
    
        }
        catch (Exception e) {
            result = ProcessingResult.error(LogStatus.EXCEPTION, "Exception while parsing data to [port].", e);
            return result;
        }
    }

    public static ProcessingResult<Long> toLong(String varName, String varValue) {
        ProcessingResult<Long> result;
        try {
            if (varName == null || varName.isEmpty()) {
                result = ProcessingResult.error(LogStatus.ERROR, "Cannot parse data because the variable name is null or empty.");
                return result;
            }
            if (varValue == null || varValue.isEmpty()) {
                result = ProcessingResult.error(LogStatus.ERROR, "Variable [" + varName + "] is null or empty; expected type is [Long].");
                return result;
            }
            
            result = ProcessingResult.success(LogStatus.INFO, "Variable [" + varName + "] was parsed successfully.", Long.parseLong(varValue));
            return result;
        }
        catch (Exception e) {
            result = ProcessingResult.error(LogStatus.EXCEPTION, "Exception while parsing variable.", e);
            return result;
        }
    }

    public static ProcessingResult<Long> toBytes(String varName, String varValue) {
        ProcessingResult<Long> result;
        try {
            if (varName == null || varName.isEmpty()) {
                result = ProcessingResult.error(LogStatus.ERROR, "Cannot parse data because the variable name is null or empty.");
                return result;
            }
            if (varValue == null || varValue.trim().isEmpty()) {
                result = ProcessingResult.error(LogStatus.ERROR, "Variable [" + varName + "] is null or empty; expected type is [bytes].");
                return result;
            }

            // split the numeric part from an optional trailing unit suffix;
            // whitespace around the value and before the suffix is tolerated
            String trimmedValue = varValue.trim();
            int suffixStart = trimmedValue.length();
            while (suffixStart > 0 && Character.isLetter(trimmedValue.charAt(suffixStart - 1)))
                suffixStart--;

            String numericPart = trimmedValue.substring(0, suffixStart).trim();
            String suffix = trimmedValue.substring(suffixStart).toUpperCase();

            // decimal (1000-based) units: KB = 1000, MB = 1000^2, GB = 1000^3
            long multiplier;
            if (suffix.isEmpty())
                multiplier = 1L;
            else if ("KB".equals(suffix))
                multiplier = 1000L;
            else if ("MB".equals(suffix))
                multiplier = 1000000L;
            else if ("GB".equals(suffix))
                multiplier = 1000000000L;
            else {
                result = ProcessingResult.error(LogStatus.ERROR, "Variable [" + varName + "] has an unsupported byte-size unit [" + suffix + "] in value [" + varValue + "].");
                return result;
            }

            // a plain value keeps the strict integer contract: bytes only
            if (suffix.isEmpty()) {
                long bytes;
                try {
                    bytes = Long.parseLong(numericPart);
                }
                catch (NumberFormatException e) {
                    result = ProcessingResult.error(LogStatus.ERROR, "Variable [" + varName + "] is not a valid byte size, value [" + varValue + "].");
                    return result;
                }
                if (bytes < 0) {
                    result = ProcessingResult.error(LogStatus.ERROR, "Variable [" + varName + "] must not be negative, value [" + varValue + "].");
                    return result;
                }

                result = ProcessingResult.success(LogStatus.INFO, "Variable [" + varName + "] was parsed successfully.", bytes);
                return result;
            }

            BigDecimal bytesDecimal;
            try {
                bytesDecimal = new BigDecimal(numericPart).multiply(BigDecimal.valueOf(multiplier));
            }
            catch (NumberFormatException e) {
                result = ProcessingResult.error(LogStatus.ERROR, "Variable [" + varName + "] is not a valid byte size, value [" + varValue + "].");
                return result;
            }

            if (bytesDecimal.signum() < 0) {
                result = ProcessingResult.error(LogStatus.ERROR, "Variable [" + varName + "] must not be negative, value [" + varValue + "].");
                return result;
            }

            long bytes;
            try {
                // fractional bytes are rounded half-up to the nearest whole byte
                bytes = bytesDecimal.setScale(0, RoundingMode.HALF_UP).longValueExact();
            }
            catch (ArithmeticException e) {
                result = ProcessingResult.error(LogStatus.ERROR, "Variable [" + varName + "] value [" + varValue + "] exceeds the maximum supported byte size.");
                return result;
            }

            result = ProcessingResult.success(LogStatus.INFO, "Variable [" + varName + "] was parsed successfully.", bytes);
            return result;
        }
        catch (Exception e) {
            result = ProcessingResult.error(LogStatus.EXCEPTION, "Exception while parsing data to [bytes] type.", e);
            return result;
        }
    }

    // BOOLEAN
    public static ProcessingResult<Boolean> toBoolean(String varName, String varValue) {
        ProcessingResult<Boolean> result;
        try {
            if (varName == null || varName.isEmpty()) {
                result = ProcessingResult.error(LogStatus.EXCEPTION, "Cannot parse data because the variable name is null or empty.");
                return result;
            }
            if (varValue == null || varValue.isEmpty()) {
                result = ProcessingResult.error(LogStatus.ERROR, "Variable [" + varName + "] is null or empty; expected type is [Boolean].");
                return result;
            }
            if (!varValue.equalsIgnoreCase("true") && !varValue.equalsIgnoreCase("false")) {
                result = ProcessingResult.error(LogStatus.ERROR, "Variable [" + varName + "] is not a valid boolean, value is [" + varValue + "].");
                return result;
            }
            
            result = ProcessingResult.success(LogStatus.INFO, "Variable [" + varName + "] was parsed successfully.", Boolean.parseBoolean(varValue));
            return result;
        }
        catch (Exception e) {
            result = ProcessingResult.error(LogStatus.EXCEPTION, "Exception while parsing data to [Boolean].", e);
            return result;
        }
    }

    // DEFAULTS
    public static ProcessingResult<String> toString(String varName, String varValue, String defaultValue) {
        if (varValue == null || varValue.isEmpty())
            return ProcessingResult.success(LogStatus.INFO, "Variable [" + varName + "] is not set; the default value is used.", defaultValue);

        return toString(varName, varValue);
    }

    public static ProcessingResult<Integer> toInt(String varName, String varValue, int defaultValue) {
        if (varValue == null || varValue.isEmpty())
            return ProcessingResult.success(LogStatus.INFO, "Variable [" + varName + "] is not set; the default value is used.", defaultValue);

        return toInt(varName, varValue);
    }

    public static ProcessingResult<Integer> toPort(String varName, String varValue, int defaultValue) {
        if (varValue == null || varValue.isEmpty())
            return ProcessingResult.success(LogStatus.INFO, "Variable [" + varName + "] is not set; the default value is used.", defaultValue);

        return toPort(varName, varValue);
    }

    public static ProcessingResult<Long> toLong(String varName, String varValue, long defaultValue) {
        if (varValue == null || varValue.isEmpty())
            return ProcessingResult.success(LogStatus.INFO, "Variable [" + varName + "] is not set; the default value is used.", defaultValue);

        return toLong(varName, varValue);
    }

    public static ProcessingResult<Long> toBytes(String varName, String varValue, long defaultValue) {
        if (varValue == null || varValue.isEmpty())
            return ProcessingResult.success(LogStatus.INFO, "Variable [" + varName + "] is not set; the default value is used.", defaultValue);

        return toBytes(varName, varValue);
    }

    public static ProcessingResult<Boolean> toBoolean(String varName, String varValue, boolean defaultValue) {
        if (varValue == null || varValue.isEmpty())
            return ProcessingResult.success(LogStatus.INFO, "Variable [" + varName + "] is not set; the default value is used.", defaultValue);

        return toBoolean(varName, varValue);
    }

    // OTHER
    public static ProcessingResult<String> toSha256(String input) {
        ProcessingResult<String> result;
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = md.digest(input.getBytes(StandardCharsets.UTF_8));

            StringBuilder hex = new StringBuilder();
            for (int i = 0;i < hashBytes.length; i++) {
                String s = Integer.toHexString(0xff & hashBytes[i]);
                if (s.length() == 1) hex.append('0');
                hex.append(s);
            }
            
            result = ProcessingResult.success(LogStatus.INFO, "Data were hashed successfully.", hex.toString());
            return result;
        } catch (NoSuchAlgorithmException e) {
            result = ProcessingResult.error(LogStatus.EXCEPTION, "SHA-256 is not available.", e);
            return result;
        }
    }

    public static ProcessingResult<String> toSha256(char[] input) {
        ProcessingResult<String> result;
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
    
            java.nio.ByteBuffer byteBuffer = StandardCharsets.UTF_8.encode(java.nio.CharBuffer.wrap(input));
            byte[] inputBytes = new byte[byteBuffer.remaining()];
            byteBuffer.get(inputBytes);
    
            byte[] hashBytes = md.digest(inputBytes);
    
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < hashBytes.length; i++) {
                String s = Integer.toHexString(0xff & hashBytes[i]);
                if (s.length() == 1) {
                    hex.append('0');
                }
                hex.append(s);
            }
            
            Arrays.fill(inputBytes, (byte) 0);
            Arrays.fill(byteBuffer.array(), (byte) 0);
            
            result = ProcessingResult.success(LogStatus.INFO, "Data were hashed successfully.", hex.toString());
            return result;
    
        } catch (NoSuchAlgorithmException e) {
            result = ProcessingResult.error(LogStatus.EXCEPTION, "SHA-256 is not available.", e);
            return result;
        }
    }
}
