package com.daniel.core.util;

import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormatSymbols;
import java.text.NumberFormat;
import java.util.Locale;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Money {

    private static final Locale LOCALE_BR = Locale.forLanguageTag("pt-BR");
    private static final NumberFormat BRL = NumberFormat.getCurrencyInstance(LOCALE_BR);

    private static final char DECIMAL_SEP = new DecimalFormatSymbols(LOCALE_BR).getDecimalSeparator();
    private static final Pattern ALLOWED = Pattern.compile("[0-9\\s\u00a0R\\$\\.,-]*");

    // Typed numbers, ASCII digits only. Plain: "1500", "12,50", "1500.5" (a dot takes one or two digits).
    // Grouped: "1.500", "1.500,00" (a dot before three digits separates thousands).
    private static final String PLAIN_NUMBER = "[0-9]+(?:,[0-9]+)?|[0-9]+\\.[0-9]{1,2}";
    private static final String GROUPED_NUMBER = "[1-9][0-9]{0,2}(?:\\.[0-9]{3})+(?:,[0-9]+)?";
    private static final Pattern TYPED_MONEY = Pattern.compile(
            "(?<before>-[ \u00a0]*)?(?:R\\$[ \u00a0]*)?(?<after>-[ \u00a0]*)?"
                    + "(?:(?<grouped>" + GROUPED_NUMBER + ")|(?<plain>" + PLAIN_NUMBER + "))");
    private static final Pattern TYPED_RATE = Pattern.compile("-?(?:" + PLAIN_NUMBER + ")");
    private static final Pattern OUTER_SPACE = Pattern.compile("^[\\s\u00a0]+|[\\s\u00a0]+$");

    private Money() {}

    /**
     * The amount typed in a money field, keeping every typed decimal place; null when nothing was
     * typed (blank or "R$" alone). A comma is always the decimal mark. A dot separates thousands
     * before groups of three digits and is a decimal mark before one or two digits. An optional
     * "R$" and "-" may come first. Any other text throws {@link NumberFormatException}.
     */
    public static BigDecimal parseDecimalOrNull(String text) {
        if (text == null) return null;
        String s = stripOuterSpace(text);
        if (s.isEmpty() || s.equals("R$")) return null;

        Matcher m = TYPED_MONEY.matcher(s);
        if (!m.matches() || (m.group("before") != null && m.group("after") != null)) {
            throw new NumberFormatException("Valor inválido: " + text);
        }
        String grouped = m.group("grouped");
        String number = grouped != null ? grouped.replace(".", "") : m.group("plain");
        BigDecimal value = new BigDecimal(number.replace(',', '.'));
        return m.group("before") != null || m.group("after") != null ? value.negate() : value;
    }

    /**
     * A typed rate, in percent: "13,75", "13.75", "110%", "-1,5". There is no thousands form, so
     * "13.750" is refused. Blank or refused text throws {@link NumberFormatException}.
     */
    public static BigDecimal parseRate(String text) {
        String s = text == null ? "" : stripOuterSpace(text);
        if (s.endsWith("%")) s = s.substring(0, s.length() - 1);
        if (!TYPED_RATE.matcher(s).matches()) throw new NumberFormatException("Taxa inválida: " + text);
        return new BigDecimal(s.replace(',', '.'));
    }

    private static String stripOuterSpace(String text) {
        return OUTER_SPACE.matcher(text).replaceAll("");
    }

    /** Cents of {@link #parseDecimalOrNull}, rounded half up; zero when nothing was typed. */
    public static long textToCentsOrZero(String input) {
        BigDecimal value = parseDecimalOrNull(input);
        if (value == null) return 0L;
        return value.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact();
    }

    public static long textToCentsSafe(String input) {
        try {
            return textToCentsOrZero(input);
        } catch (Exception e) {
            throw new IllegalArgumentException("Valor inválido. Use algo como 1234,56");
        }
    }

    public static String centsToCurrencyText(long cents) {
        synchronized (BRL) {
            return BRL.format(BigDecimal.valueOf(cents, 2));
        }
    }

    public static String centsToText(long cents) {
        return centsToCurrencyText(cents);
    }

    static boolean isEditableCurrencyText(String text) {
        return text == null || ALLOWED.matcher(text).matches();
    }

    public static TextFormatter<String> currencyFormatterEditable() {
        UnaryOperator<TextFormatter.Change> filter = change -> {
            String n = change.getControlNewText();
            if (!isEditableCurrencyText(n)) return null;
            return change;
        };
        return new TextFormatter<>(filter);
    }

    public static void applyCurrencyFormatOnBlur(TextField field) {
        field.focusedProperty().addListener((obs, was, is) -> {
            if (was && !is) {
                String t = field.getText();
                String formatted = reformatOnBlur(t);
                if (!java.util.Objects.equals(t, formatted)) field.setText(formatted);
            }
        });
    }

    /**
     * Text a currency field shows after losing focus. Blank or unparsable texts (the editable
     * filter admits "1,2,3", "-", "R") stay exactly as typed so the user can correct them; the
     * validation boundary of the form reports them, never the blur listener.
     */
    public static String reformatOnBlur(String text) {
        if (text == null || text.trim().isBlank()) return text;
        try {
            return centsToCurrencyText(textToCentsOrZero(text));
        } catch (RuntimeException unparsable) {
            return text;
        }
    }

    public static void applyFormatOnBlur(TextField field) {
        applyCurrencyFormatOnBlur(field);
    }
}
