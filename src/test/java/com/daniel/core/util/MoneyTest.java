package com.daniel.core.util;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class MoneyTest {

    // ===== one grammar for typed money =====

    private static final String NBSP = "\u00a0";

    private static final List<String> REFUSED = List.of(
            "1,234.56", "0.500", "1.234.56", "1.23,45", "1234.567", "1500.500", "1.5000",
            "1,2,3", "12,", ",50", ".5", "-", "R", "--5", "R$R$5", "-R$ -5",
            "1 500", "12 50", "1" + NBSP + "500",
            "1e3", "0x10", "NaN", "+5", "abc",
            "\u0661\u0665\u0660\u0660", "\uff11\uff12,50");

    @Test
    void typedMoney_acceptedFormsKeepTheirOrderOfMagnitude() {
        var table = Map.ofEntries(
                Map.entry("1.500", 150_000L),
                Map.entry("12.500", 1_250_000L),
                Map.entry("1.500,00", 150_000L),
                Map.entry("1.234,56", 123_456L),
                Map.entry("1.000.000", 100_000_000L),
                Map.entry("1500", 150_000L),
                Map.entry("1500.5", 150_050L),
                Map.entry("12.50", 1_250L),
                Map.entry("-1.500", -150_000L),
                Map.entry("R$ -1.500", -150_000L),
                Map.entry("-R$ 1.500", -150_000L),
                Map.entry("- R$" + NBSP + "1.500", -150_000L),
                Map.entry("R$ 1.500", 150_000L),
                Map.entry("R$" + NBSP + "1.500", 150_000L),
                Map.entry(NBSP + "1.500" + NBSP, 150_000L),
                Map.entry("  R$1.500  ", 150_000L),
                Map.entry("1,234", 123L),
                Map.entry("1,005", 101L));
        List<String> wrong = new ArrayList<>();
        table.forEach((text, cents) -> {
            String got = centsOrError(text);
            if (!got.equals(String.valueOf(cents))) wrong.add("'" + text + "' -> " + got + ", expected " + cents);
        });
        assertEquals(List.of(), wrong);
    }

    @Test
    void typedMoney_anyOtherFormIsRefused() {
        List<String> accepted = new ArrayList<>();
        for (String text : REFUSED) {
            String got = centsOrError(text);
            if (!got.equals("NumberFormatException")) accepted.add("'" + text + "' -> " + got);
        }
        assertEquals(List.of(), accepted);
    }

    @Test
    void safe_everyRefusedForm_throwsIllegalArgumentException() {
        List<String> accepted = new ArrayList<>();
        for (String text : REFUSED) {
            try {
                accepted.add("'" + text + "' -> " + Money.textToCentsSafe(text));
            } catch (IllegalArgumentException expected) {
                // refused
            }
        }
        assertEquals(List.of(), accepted);
    }

    @Test
    void blur_showsThousandsAsThousandsAndLeavesRefusedTextAsTyped() {
        List<String> wrong = new ArrayList<>();
        String expected = Money.centsToCurrencyText(150_000L);
        if (!expected.equals(Money.reformatOnBlur("1.500"))) wrong.add("1.500 -> " + Money.reformatOnBlur("1.500"));
        for (String text : REFUSED) {
            String shown = Money.reformatOnBlur(text);
            if (!text.equals(shown)) wrong.add("'" + text + "' -> " + shown);
        }
        assertEquals(List.of(), wrong);
    }

    private static String centsOrError(String text) {
        try {
            return String.valueOf(Money.textToCentsOrZero(text));
        } catch (RuntimeException e) {
            return e.getClass().getSimpleName();
        }
    }

    @Test
    void editableFilter_acceptsTheCurrencyTextUsedWhenReopeningScenarios() {
        String formatted = Money.centsToText(100_000L);
        assertTrue(Money.isEditableCurrencyText(formatted), formatted);
        assertTrue(Money.isEditableCurrencyText("R$\u00a01.000,00"));
        assertFalse(Money.isEditableCurrencyText("abc"));
    }

    // ===== textToCentsOrZero =====

    @Test
    void decimalSettlement_usesHalfUpWithoutBinaryFloatingPoint() {
        assertEquals(101L, Money.textToCentsOrZero("1,005"));
        assertEquals(-101L, Money.textToCentsOrZero("-1,005"));
    }

    @Test
    void valuesOutsideLongCents_areRejectedInsteadOfSaturated() {
        assertThrows(ArithmeticException.class, () -> Money.textToCentsOrZero("92233720368547758,08"));
        assertThrows(ArithmeticException.class, () -> Money.textToCentsOrZero("-92233720368547758,09"));
    }

    @Test
    void nonFiniteValues_areRejectedInsteadOfZeroOrMaximum() {
        assertThrows(NumberFormatException.class, () -> Money.textToCentsOrZero("NaN"));
        assertThrows(NumberFormatException.class, () -> Money.textToCentsOrZero("Infinity"));
    }

    @Test
    void formattingAndParsing_preserveAllCentsAtLongLimits() {
        for (long value : new long[]{Long.MAX_VALUE, Long.MIN_VALUE, 9007199254740993L}) {
            assertEquals(value, Money.textToCentsOrZero(Money.centsToCurrencyText(value)));
        }
    }

    @Test
    void null_returnsZero() {
        assertEquals(0L, Money.textToCentsOrZero(null));
    }

    @Test
    void emptyString_returnsZero() {
        assertEquals(0L, Money.textToCentsOrZero(""));
    }

    @Test
    void blankString_returnsZero() {
        assertEquals(0L, Money.textToCentsOrZero("   "));
    }

    @Test
    void plainInteger_parsedCorrectly() {
        // "1000" → 100000 cents (R$ 1000,00)
        assertEquals(100000L, Money.textToCentsOrZero("1000"));
    }

    @Test
    void brazilianFormat_dotGrouping_commaDecimal() {
        // "1.250,00" → 125000 cents (R$ 1250,00)
        assertEquals(125000L, Money.textToCentsOrZero("1.250,00"));
    }

    @Test
    void brazilianFormat_commaDecimalOnly() {
        // "12,50" → 1250 cents
        assertEquals(1250L, Money.textToCentsOrZero("12,50"));
    }

    @Test
    void withCurrencySymbol_parsed() {
        // "R$ 50,00" → 5000 cents
        assertEquals(5000L, Money.textToCentsOrZero("R$ 50,00"));
    }

    @Test
    void negativeValue_parsed() {
        // "-12,50" → -1250 cents
        assertEquals(-1250L, Money.textToCentsOrZero("-12,50"));
    }

    @Test
    void negativeBrazilianFormat() {
        // "-1.250,00" → -125000 cents
        assertEquals(-125000L, Money.textToCentsOrZero("-1.250,00"));
    }

    @Test
    void decimalWithDotOnly() {
        // "12.50" — only dot, no comma → treated as decimal point
        assertEquals(1250L, Money.textToCentsOrZero("12.50"));
    }

    @Test
    void zeroValue() {
        assertEquals(0L, Money.textToCentsOrZero("0"));
    }

    @Test
    void zeroCommaZero() {
        assertEquals(0L, Money.textToCentsOrZero("0,00"));
    }

    // ===== textToCentsSafe =====

    @Test
    void safe_validInput_delegatesToOrZero() {
        assertEquals(1250L, Money.textToCentsSafe("12,50"));
    }

    // ===== centsToCurrencyText / centsToText =====

    @Test
    void centsToCurrencyText_roundTrip() {
        // Format then parse back — must recover original cents
        long original = 125050L;
        String formatted = Money.centsToCurrencyText(original);
        long recovered = Money.textToCentsOrZero(formatted);
        assertEquals(original, recovered);
    }

    @Test
    void centsToCurrencyText_zero_roundTrip() {
        String formatted = Money.centsToCurrencyText(0L);
        long recovered = Money.textToCentsOrZero(formatted);
        assertEquals(0L, recovered);
    }

    @Test
    void centsToCurrencyText_containsValue() {
        // R$ 12,50 — must contain "12" and "50"
        String result = Money.centsToCurrencyText(1250L);
        assertTrue(result.contains("12"), "Expected '12' in: " + result);
        assertTrue(result.contains("50"), "Expected '50' in: " + result);
    }

    @Test
    void centsToText_sameAsCentsToCurrencyText() {
        long cents = 99900L;
        assertEquals(Money.centsToCurrencyText(cents), Money.centsToText(cents));
    }

    @Test
    void centsToCurrencyText_largeAmount_roundTrip() {
        long original = 1_000_000_00L; // R$ 1.000.000,00
        String formatted = Money.centsToCurrencyText(original);
        long recovered = Money.textToCentsOrZero(formatted);
        assertEquals(original, recovered);
    }

    @Test
    void negativeCents_roundTrip() {
        long original = -125050L;
        String formatted = Money.centsToCurrencyText(original);
        long recovered = Money.textToCentsOrZero(formatted);
        assertEquals(original, recovered);
    }

    // ===== Edge cases — textToCentsOrZero =====

    @Test
    void oneCent_minimumAmount() {
        // "0,01" → 1 cent
        assertEquals(1L, Money.textToCentsOrZero("0,01"));
    }

    @Test
    void largeAmountMultipleThousandGroups() {
        // "1.000.000,50" → multiple dot groups + comma decimal
        assertEquals(100_000_050L, Money.textToCentsOrZero("1.000.000,50"));
    }

    @Test
    void currencySymbolOnly_returnsZero() {
        // "R$" after strip → blank → 0
        assertEquals(0L, Money.textToCentsOrZero("R$"));
    }

    @Test
    void currencySymbolWithNbsp_returnsZero() {
        // "R$\u00A0" after strip + NBSP removal → blank → 0
        assertEquals(0L, Money.textToCentsOrZero("R$\u00A0"));
    }

    @Test
    void leadingAndTrailingSpaces_stripped() {
        // "  12,50  " → 1250 cents
        assertEquals(1250L, Money.textToCentsOrZero("  12,50  "));
    }

    @Test
    void negativeWithCurrencySymbol_parsed() {
        // "R$ -12,50" → should produce -1250 cents
        // Negative sign comes AFTER R$ is stripped
        assertEquals(-1250L, Money.textToCentsOrZero("R$ -12,50"));
    }

    @Test
    void wholeNumberFiveDigits() {
        // "99999" → 9999900 cents
        assertEquals(9_999_900L, Money.textToCentsOrZero("99999"));
    }

    @Test
    void decimalDotFormat_threeDigits() {
        // "100.50" — dot-only (no comma) → treated as decimal
        assertEquals(10050L, Money.textToCentsOrZero("100.50"));
    }

    // ===== textToCentsSafe — error path =====

    @Test
    void safe_invalidInput_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class,
                () -> Money.textToCentsSafe("abc"));
    }

    @Test
    void safe_alphabeticMixed_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class,
                () -> Money.textToCentsSafe("12abc"));
    }

    // ===== centsToCurrencyText — formatting checks =====

    @Test
    void centsToCurrencyText_negativeAmount_containsDigits() {
        String result = Money.centsToCurrencyText(-1250L);
        assertTrue(result.contains("12"), "Expected '12' in: " + result);
        assertTrue(result.contains("50"), "Expected '50' in: " + result);
    }

    @Test
    void centsToCurrencyText_oneCent_roundTrip() {
        long original = 1L;
        String formatted = Money.centsToCurrencyText(original);
        long recovered = Money.textToCentsOrZero(formatted);
        assertEquals(original, recovered);
    }

    @Test
    void centsToCurrencyText_largePrecise_roundTrip() {
        long original = 9_999_999_99L; // R$ 99.999.999,99
        String formatted = Money.centsToCurrencyText(original);
        long recovered = Money.textToCentsOrZero(formatted);
        assertEquals(original, recovered);
    }
}
