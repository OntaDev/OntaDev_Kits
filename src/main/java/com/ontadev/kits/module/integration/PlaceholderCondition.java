package com.ontadev.kits.module.integration;

import java.math.BigDecimal;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class PlaceholderCondition {

    private static final Pattern EXPRESSION = Pattern.compile("^\\s*(%[a-zA-Z0-9_.:-]+%)\\s*(==|!=|>=|<=|>|<)\\s*(.+?)\\s*$");
    private static final Pattern NUMBER = Pattern.compile("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)");

    private PlaceholderCondition() {
    }

    static boolean matches(String expression, Function<String, String> resolve) {
        if (expression == null || expression.length() > 512) {
            return false;
        }

        Matcher matcher = EXPRESSION.matcher(expression);
        if (!matcher.matches()) {
            return false;
        }

        String placeholder = matcher.group(1);
        String actual = resolve.apply(placeholder);
        if (actual == null || actual.isBlank() || actual.length() > 512 || actual.trim().equals(placeholder)) {
            return false;
        }

        String expected = matcher.group(3).trim();
        if (expected.isEmpty() || expected.indexOf('%') >= 0) {
            return false;
        }

        actual = actual.trim();
        String operator = matcher.group(2);
        if ("==".equals(operator)) {
            return actual.equals(expected);
        }
        if ("!=".equals(operator)) {
            return !actual.equals(expected);
        }
        if (!NUMBER.matcher(actual).matches() || !NUMBER.matcher(expected).matches()) {
            return false;
        }

        int comparison = new BigDecimal(actual).compareTo(new BigDecimal(expected));
        switch (operator) {
            case ">=": return comparison >= 0;
            case "<=": return comparison <= 0;
            case ">": return comparison > 0;
            case "<": return comparison < 0;
            default: return false;
        }
    }
}
