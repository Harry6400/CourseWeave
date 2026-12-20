package com.smartcourse.backend.teaching.extraction;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/** Bounded lexical inspection of one pandas merge call. Nested arguments and quoted commas are not column separators. */
public final class MergeKeys {
    public record Argument(int columns, int end, String variable) {}
    private record Named(String name, int start, int end) {}
    private static final Pattern PARAM = Pattern.compile("\\s*(on|left_on|right_on)\\s*=\\s*");
    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_]\\w{0,62}");

    private MergeKeys() {}

    /**
     * start is immediately after the opening parenthesis. A dynamic expression is not proof of multiple keys.
     * Return the end of the argument, so that a selected quotation always contains the key list.
     */
    public static Argument inspect(String source, int start, int limit) {
        var key = next(source, start, Math.min(limit, start + 300));
        if (key == null) return new Argument(0, start, null);
        String value = source.substring(key.start(), key.end()).stripTrailing();
        if (IDENTIFIER.matcher(value).matches()) return new Argument(0, key.end(), value);
        int count = literalList(value);
        if (count == 0 && literal(value)) count = 1;
        return new Argument(count, key.end(), null);
    }

    // Recommendations need a complete pair of mappings. Graph discovery can use a partial clue.
    static Argument verified(PythonLines.Line line, int start, int limit) {
        if (limit - start > 300) return null;
        String code = line.visible();
        var first = next(code, start, limit);
        if (first == null) return null;
        var second = next(code, first.end() + 1, limit);
        String value = line.raw().substring(first.start(), first.end()).strip();
        if (first.name().equals("on")) {
            if (second != null) return null;
            if (IDENTIFIER.matcher(value).matches()) return new Argument(0, first.end(), value);
            return new Argument(distinctColumns(value), first.end(), null);
        }
        if (second == null || second.name().equals("on") || second.name().equals(first.name())
                || next(code, second.end() + 1, limit) != null) return null;
        int count = distinctColumns(value);
        String other = line.raw().substring(second.start(), second.end()).strip();
        return count >= 2 && count == distinctColumns(other) ? new Argument(count, second.end(), null) : null;
    }

    private static Named next(String source, int start, int limit) {
        int argument = start;
        int end = Math.min(source.length(), limit);
        int depth = 0;
        for (int p = start; p < end; p++) {
            char ch = source.charAt(p);
            if (ch == '\'' || ch == '"') {
                p = quoteEnd(source, p, end);
            } else if (ch == '#') {
                while (p < end && source.charAt(p) != '\n') p++;
            } else if (ch == '(' || ch == '[' || ch == '{') depth++;
            else if (depth > 0 && (ch == ')' || ch == ']' || ch == '}')) depth--;
            else if (depth == 0 && (ch == ',' || ch == ')')) {
                var param = PARAM.matcher(source).region(argument, p);
                if (param.lookingAt()) return new Named(param.group(1), param.end(), p);
                if (ch == ')') break;
                argument = p + 1;
            }
        }
        return null;
    }

    /** Only a direct list of literal column labels, never an arbitrary iterable or a comprehension. */
    static int literalList(String value) {
        return literalList(value, null);
    }

    static int distinctColumns(String value) {
        return literalList(value, new HashSet<>());
    }

    private static int literalList(String value, Set<String> distinct) {
        if (value.length() > 300 || !value.startsWith("[") || !value.endsWith("]")) return 0;
        int start = 1, count = 0;
        for (int p = 1; p < value.length(); p++) {
            char ch = value.charAt(p);
            if (ch == '\'' || ch == '"') p = quoteEnd(value, p, value.length());
            else if (ch == ',' || p == value.length() - 1) {
                var label = value.substring(start,p).strip();
                if (label.isEmpty() && ch == ']') return count;
                if (!literal(label)) return 0;
                if (distinct != null) {
                    // Do not guess whether differently escaped names denote the same column.
                    if (label.contains("\\")) return 0;
                    String key = Character.isDigit(label.charAt(0)) ? "n:" + label
                            : "s:" + label.substring(1, label.length() - 1);
                    if (!distinct.add(key)) return 0;
                }
                count++;
                start = p + 1;
            }
        }
        return start == value.length() ? count : 0;
    }

    private static boolean literal(String value) {
        if (value.isEmpty()) return false;
        char c = value.charAt(0);
        if (c == '\'' || c == '"') return value.length() > 1 && quoteEnd(value,0,value.length()) == value.length()-1;
        return value.chars().allMatch(Character::isDigit);
    }

    private static int quoteEnd(String text, int open, int limit) {
        for (int i = open + 1; i < limit; i++) {
            if (text.charAt(i) == '\\') i++;
            else if (text.charAt(i) == text.charAt(open)) return i;
        }
        return limit;
    }
}
