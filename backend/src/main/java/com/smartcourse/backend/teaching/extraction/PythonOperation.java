package com.smartcourse.backend.teaching.extraction;

import java.util.regex.Pattern;

/** Conservative evidence from one visible Python expression. No execution or inference of cell output. */
public enum PythonOperation {
    SUM, MEAN, MAX, MIN, MEDIAN, IS_MISSING, DROP_MISSING, FILL_ZERO,
    FORWARD, BACKWARD, MARK_DUPLICATES, KEEP_FIRST, KEEP_LAST, MULTIPLE_KEYS;

    private static final Pattern CALL = Pattern.compile(
            "\\.(sum|mean|max|min|median|agg|aggregate|isna|isnull|dropna|fillna|ffill|bfill|duplicated|drop_duplicates|merge)\\s*\\(");
    private static final Pattern WINDOW = Pattern.compile("\\.(?:rolling|expanding|ewm)\\s*\\(");
    private static final Pattern STATISTIC = Pattern.compile(
            "\\s*(?:func\\s*=\\s*)?(['\"])(sum|mean|min|max|median)\\1\\s*");
    private static final Pattern GROUP = Pattern.compile("\\.groupby\\s*\\([^()]*\\)(?:\\.\\w+|\\[[^\\]]+])*\\s*$");
    private static final Pattern ZERO = Pattern.compile("\\s*(?:value\\s*=\\s*)?0(?:\\.0+)?\\s*(?=[,)])");
    private static final Pattern KEEP = Pattern.compile("\\bkeep\\s*=\\s*");

    private static final Pattern ALL_DUPLICATES = Pattern.compile("(?:^|,)\\s*keep\\s*=\\s*False\\s*(?:,|$)");
    private static final Pattern DEFINITION = Pattern.compile("^([a-zA-Z_]\\w{0,62})\\s*=\\s*(\\[.*])\\s*$");
    public record Example(PythonOperation operation, boolean grouped, boolean markAll,
                          boolean adjacentDefinition, int keyCount) {}
    private static final Example UNKNOWN = new Example(null, false, false, false, 0);

    public static Example read(String quote) {
        if (quote == null || quote.length() > 512) return UNKNOWN;
        var lines = PythonLines.read(new SourceBlocks.Block("", quote, true, 1));
        if (lines.size() != 1) return UNKNOWN;
        return inspect(lines.get(0), null);
    }

    /** Match the cited call, even when the short excerpt cuts off its closing parenthesis.
     * Never search a different fragment or carry a binding across an intervening instruction. */
    public static Example read(String quote, String context) {
        if (context == null || context.isBlank() || context.equals(quote)) return read(quote);
        if (quote == null || quote.isBlank() || quote.length() > 512 || context.length() > 1024) return UNKNOWN;
        String source = context.replace("\r\n", "\n");
        String cited = quote.replace("\r\n", "\n");
        int start = source.indexOf(cited);
        if (start < 0 || start != source.lastIndexOf(cited)) return UNKNOWN;
        int end = start + cited.length();
        int offset = 0;
        PythonLines.Line previous = null;
        Example found = null;
        for (var line : PythonLines.read(new SourceBlocks.Block("", source, true, 1))) {
            int pos = source.indexOf(line.raw(), offset);
            if (pos < 0) return UNKNOWN;
            if (pos >= end) break;
            var call = CALL.matcher(line.visible());
            while (call.find()) {
                if (pos + call.start() < start || pos + call.end() > end) continue;
                if (found != null) return UNKNOWN;
                found = inspect(line, pos == offset + 1 ? previous : null);
            }
            previous = line;
            offset = pos + line.raw().length();
        }
        return found == null ? UNKNOWN : found;
    }

    private static Example inspect(PythonLines.Line line, PythonLines.Line prior) {
        String code = line.visible();
        var call = CALL.matcher(code);
        if (code.contains(";") || !call.find() || WINDOW.matcher(code).find()) return UNKNOWN;
        boolean grouped = GROUP.matcher(code.substring(0, call.start())).find();
        int start = call.end();
        String name = call.group(1);
        int end = closingParenthesis(code, start);
        if (end < 0 || call.find()) return UNKNOWN;
        if (name.equals("merge")) {
            var keys = MergeKeys.verified(line, start, end + 1);
            if (keys == null) return UNKNOWN;
            if (keys.columns() >= 2) return new Example(MULTIPLE_KEYS, false, false, false, keys.columns());
            if (keys.variable() == null || prior == null || prior.nested() || line.nested()) return UNKNOWN;
            var set = DEFINITION.matcher(prior.visible());
            if (!set.matches() || !keys.variable().equals(set.group(1))) return UNKNOWN;
            int count = MergeKeys.distinctColumns(prior.raw().substring(set.start(2), set.end(2)));
            return count < 2 ? UNKNOWN : new Example(MULTIPLE_KEYS, false, false, true, count);
        }
        var operation = switch (name) {
            case "isna", "isnull" -> IS_MISSING;
            case "dropna" -> DROP_MISSING;
            case "fillna" -> ZERO.matcher(code).region(start, code.length()).lookingAt() ? FILL_ZERO : null;
            case "ffill" -> FORWARD;
            case "bfill" -> BACKWARD;
            case "duplicated" -> MARK_DUPLICATES;
            case "drop_duplicates" -> literalKeep(line, start);
            case "agg", "aggregate" -> {
                var function = STATISTIC.matcher(line.raw()).region(start, end);
                yield function.matches() ? valueOf(function.group(2).toUpperCase(java.util.Locale.ROOT)) : null;
            }
            case "sum", "mean", "min", "max", "median" -> valueOf(name.toUpperCase(java.util.Locale.ROOT));
            default -> null;
        };
        boolean all = operation == MARK_DUPLICATES &&
                ALL_DUPLICATES.matcher(code.substring(start, end)).find();
        return new Example(operation, grouped, all, false, 0);
    }

    private static int closingParenthesis(String code, int start) {
        int depth = 1;
        for (int i = start; i < code.length(); i++) {
            if (code.charAt(i) == '(') depth++;
            else if (code.charAt(i) == ')' && --depth == 0) return i;
        }
        return -1;
    }

    private static PythonOperation literalKeep(PythonLines.Line line, int start) {
        String code = line.visible();
        int end = code.indexOf(')', start);
        if (end < 0 || code.substring(start, end).contains("(")) return null;
        var arg = KEEP.matcher(code).region(start, end);
        if (!arg.find()) return null;
        String raw = line.raw().substring(arg.end(), end).strip();
        if (arg.find()) return null;
        return switch (raw) {
            case "'first'", "\"first\"" -> KEEP_FIRST;
            case "'last'", "\"last\"" -> KEEP_LAST;
            default -> null;
        };
    }
}
