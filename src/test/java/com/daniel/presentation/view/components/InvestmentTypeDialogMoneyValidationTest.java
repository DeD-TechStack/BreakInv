package com.daniel.presentation.view.components;

import com.daniel.core.domain.entity.Enums.InvestmentTypeEnum;
import com.daniel.core.util.Money;
import com.daniel.presentation.view.FxTestSupport;
import com.daniel.presentation.view.components.InvestmentTypeDialog.InvestmentTypeData;

import javafx.event.ActionEvent;
import javafx.scene.control.ComboBox;
import javafx.scene.control.RadioButton;
import javafx.scene.control.TextField;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The editable currency filter lets "1,2,3", "-" or "R" through; those texts must be caught at
 * the dialog's validation boundary (a field error, not a NumberFormatException from the result
 * converter) and the blur reformatting must leave an unparsable text untouched instead of
 * throwing on the FX thread.
 */
class InvestmentTypeDialogMoneyValidationTest {

    static InvestmentTypeData existing() {
        return new InvestmentTypeData("CDB", "RENDA_FIXA", "ALTA", LocalDate.of(2026, 1, 1), new BigDecimal("12.5"),
                new BigDecimal("1000.00"), "PREFIXADO", null, null, null, null, null);
    }

    @Test
    void validation_namesInvalidMoneyTexts_insteadOfThrowingInTheResultConverter() {
        FxTestSupport.runAndWait(() -> {
            InvestmentTypeDialog d = new InvestmentTypeDialog("Editar", existing());
            for (String bad : List.of("1,2,3", "-", "R")) {
                d.investedValueField().setText(bad);
                List<String> errors = d.validationErrors();
                assertFalse(errors.isEmpty(), "'" + bad + "' must be a validation error");
                assertTrue(errors.stream().anyMatch(e -> e.contains("Valor")), bad + " -> " + errors);
                assertEquals(bad, d.investedValueField().getText(), "the text being edited is preserved");
            }
            d.investedValueField().setText("1.234,56");
            assertTrue(d.validationErrors().isEmpty(), d.validationErrors().toString());
            assertEquals(0, new BigDecimal("1234.56").compareTo(d.buildResult().investedValue()));
        });
    }

    @Test
    void validation_purchasePriceInvalid_isReportedToo() {
        FxTestSupport.runAndWait(() -> {
            InvestmentTypeDialog d = new InvestmentTypeDialog("Editar", existing());
            d.purchasePriceField().setText("-");
            List<String> errors = d.validationErrors();
            assertTrue(errors.stream().anyMatch(e -> e.contains("Preço")), errors.toString());
        });
    }

    // ── typed numbers ──────────────────────────────────────────────────────

    /** A record every field of which is valid, so the only errors are the ones a test types in. */
    static InvestmentTypeData record(BigDecimal indexPercentage) {
        return new InvestmentTypeData("CDB", "RENDA_FIXA", "ALTA", LocalDate.of(2026, 1, 1), new BigDecimal("12.5"),
                new BigDecimal("1000.00"), "POS_FIXADO", "CDI", indexPercentage, null, null, null);
    }

    static TextField textField(InvestmentTypeDialog d, String name) {
        try {
            Field f = InvestmentTypeDialog.class.getDeclaredField(name);
            f.setAccessible(true);
            return (TextField) f.get(d);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(name, e);
        }
    }

    /** The validation messages, or a failed assertion: validation must never throw. */
    private static List<String> errorsOf(InvestmentTypeDialog d) {
        return assertDoesNotThrow(d::validationErrors);
    }

    @Test
    void money_thousandsDotIsKept_andTheUsFormIsRefused() {
        FxTestSupport.runAndWait(() -> {
            InvestmentTypeDialog d = new InvestmentTypeDialog("Editar", existing());
            d.investedValueField().setText("1.500");
            d.purchasePriceField().setText("12.500");
            assertEquals(List.of(), errorsOf(d));
            InvestmentTypeData result = d.buildResult();
            assertAll(
                    () -> assertEquals(0, new BigDecimal("1500").compareTo(result.investedValue()), "" + result.investedValue()),
                    () -> assertEquals(0, new BigDecimal("12500").compareTo(result.purchasePrice()), "" + result.purchasePrice()));

            d.investedValueField().setText("1,234.56");
            d.purchasePriceField().setText("1,234.56");
            List<String> errors = errorsOf(d);
            assertAll(
                    () -> assertTrue(errors.contains("Valor investido inválido: 1,234.56 (use algo como 1234,56)"), errors.toString()),
                    () -> assertTrue(errors.contains("Preço de compra inválido: 1,234.56 (use algo como 35,50)"), errors.toString()));
        });
    }

    @Test
    void rates_invalidTextIsAValidationLine_neverAnExceptionOrAnotherNumber() {
        FxTestSupport.runAndWait(() -> {
            InvestmentTypeDialog d = new InvestmentTypeDialog("Editar", record(null));
            TextField profitability = textField(d, "profitabilityField");
            TextField index = textField(d, "indexPercentageField");
            List<String> problems = new ArrayList<>();
            for (String bad : List.of("12,", ",5")) {
                profitability.setText(bad);
                String line = "Rentabilidade inválida: " + bad + " (use algo como 13,75)";
                List<String> errors = errorsOf(d);
                if (!errors.equals(List.of(line))) problems.add("rentabilidade '" + bad + "' -> " + errors);
            }
            profitability.setText("13,75");
            for (String bad : List.of("1.100", "13.750", "1,2,3", "12,", "abc", "1e2", "%")) {
                index.setText(bad);
                String line = "Percentual do índice inválido: " + bad + " (use algo como 110 ou 110,5)";
                List<String> errors = errorsOf(d);
                if (!errors.equals(List.of(line))) problems.add("índice '" + bad + "' -> " + errors);
            }
            assertEquals(List.of(), problems);
        });
    }

    @Test
    void rates_acceptCommaDotAndPercentSign() {
        FxTestSupport.runAndWait(() -> {
            InvestmentTypeDialog d = new InvestmentTypeDialog("Editar", record(null));
            textField(d, "profitabilityField").setText("13.75");
            textField(d, "indexPercentageField").setText(" 110,5% ");
            assertEquals(List.of(), errorsOf(d));
            InvestmentTypeData result = assertDoesNotThrow(d::buildResult);
            assertEquals(0, new BigDecimal("13.75").compareTo(result.profitability()));
            assertEquals(0, new BigDecimal("110.5").compareTo(result.indexPercentage()));
        });
    }

    @Test
    void storedIndexPercentage_survivesAnUntouchedEdit() {
        FxTestSupport.runAndWait(() -> {
            List<String> problems = new ArrayList<>();
            for (String stored : List.of("110.125", "110", "1.1E+2")) {
                BigDecimal value = new BigDecimal(stored);
                InvestmentTypeDialog d = new InvestmentTypeDialog("Editar", record(value));
                List<String> errors = errorsOf(d);
                if (!errors.isEmpty()) {
                    problems.add(stored + " -> " + errors);
                    continue;
                }
                BigDecimal saved = d.buildResult().indexPercentage();
                if (value.compareTo(saved) != 0) problems.add(stored + " -> " + saved);
            }
            assertEquals(List.of(), problems);
        });
    }

    @Test
    void quantity_isAWholeNumberWithOptionalThousandsDots() {
        FxTestSupport.runAndWait(() -> {
            InvestmentTypeDialog d = new InvestmentTypeDialog("Editar", existing());
            TextField quantity = textField(d, "quantityField");
            List<String> problems = new ArrayList<>();
            for (String bad : List.of("10,5", "100,00", "1.50", "abc", "-5", "99999999999", "0.500", "1 500")) {
                quantity.setText(bad);
                String line = "Quantidade inválida: " + bad + " (use um número inteiro, como 1500 ou 1.500)";
                List<String> errors = errorsOf(d);
                if (!errors.equals(List.of(line))) problems.add("'" + bad + "' -> " + errors);
            }
            for (var good : Map.of("1.500", 1500, "100", 100, " 12 ", 12, "1.000.000", 1_000_000).entrySet()) {
                quantity.setText(good.getKey());
                List<String> errors = errorsOf(d);
                Integer read = errors.isEmpty() ? d.buildResult().quantity() : null;
                if (!good.getValue().equals(read)) problems.add("'" + good.getKey() + "' -> " + read + " " + errors);
            }
            quantity.setText("");
            assertNull(d.buildResult().quantity());
            assertEquals(List.of(), problems);
        });
    }

    @Test
    void openingImport_reportsOneLinePerQuantityProblem() {
        FxTestSupport.runAndWait(() -> {
            InvestmentTypeDialog d = new InvestmentTypeDialog("Criar", null);
            ((RadioButton) read(d, "openingImport")).setSelected(true);
            TextField quantity = textField(d, "quantityField");

            quantity.setText("abc");
            List<String> invalid = errorsOf(d).stream().filter(e -> e.startsWith("Quantidade")).toList();
            assertEquals(List.of("Quantidade inválida: abc (use um número inteiro, como 1500 ou 1.500)"), invalid);

            @SuppressWarnings("unchecked")
            ComboBox<InvestmentTypeEnum> type = (ComboBox<InvestmentTypeEnum>) read(d, "typeCombo");
            type.setValue(InvestmentTypeEnum.ACAO);
            quantity.setText("");
            List<String> blank = errorsOf(d).stream().filter(e -> e.startsWith("Quantidade")).toList();
            assertEquals(List.of("Quantidade inteira é obrigatória para importar saldo de ação/FII"), blank);
        });
    }

    private static Object read(InvestmentTypeDialog d, String name) {
        try {
            Field f = InvestmentTypeDialog.class.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(d);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(name, e);
        }
    }

    /** Types price and quantity, then commits the price as Enter does. */
    private static void autofill(InvestmentTypeDialog d, String price, String quantity) {
        d.purchasePriceField().setText(price);
        textField(d, "quantityField").setText(quantity);
        assertDoesNotThrow(() -> d.purchasePriceField().getOnAction().handle(new ActionEvent()),
                price + " x " + quantity);
    }

    @Test
    void autofill_multipliesPriceByQuantityReadingTheThousandsDot() {
        InvestmentTypeDialog[] dialog = new InvestmentTypeDialog[1];
        FxTestSupport.runAndWait(() -> {
            dialog[0] = new InvestmentTypeDialog("Editar", existing());
            autofill(dialog[0], "1.500", "1.500");
        });
        // the value is written in a later pulse
        FxTestSupport.runAndWait(() -> assertEquals("2250000,00", dialog[0].investedValueField().getText()));
    }

    @Test
    void autofill_leavesTheValueAloneWhenPriceQuantityOrProductIsInvalid() {
        InvestmentTypeDialog[] dialog = new InvestmentTypeDialog[1];
        String[] before = new String[1];
        FxTestSupport.runAndWait(() -> {
            dialog[0] = new InvestmentTypeDialog("Editar", existing());
            before[0] = dialog[0].investedValueField().getText();
        });
        String[][] cases = {
                {"1,234.56", "10"},
                {"-", "10"},
                {"10,00", "10,5"},
                {"10,00", "abc"},
                {"10,00", "99999999999"},
                {"90.000.000.000.000.000,00", "2"},
                {"92.000.000.000.000,00", "2147483647"},
        };
        List<String> problems = new ArrayList<>();
        for (String[] c : cases) {
            FxTestSupport.runAndWait(() -> autofill(dialog[0], c[0], c[1]));
            FxTestSupport.runAndWait(() -> {
                String now = dialog[0].investedValueField().getText();
                if (!before[0].equals(now)) {
                    problems.add(c[0] + " x " + c[1] + " -> " + now);
                    dialog[0].investedValueField().setText(before[0]);
                }
            });
        }
        assertEquals(List.of(), problems);
    }

    @Test
    void blurReformat_keepsUnparsableTextAndFormatsValidOnes() {
        assertEquals("1,2,3", Money.reformatOnBlur("1,2,3"));
        assertEquals("-", Money.reformatOnBlur("-"));
        assertEquals("R", Money.reformatOnBlur("R"));
        assertEquals("   ", Money.reformatOnBlur("   "));
        assertEquals(Money.centsToCurrencyText(1250L), Money.reformatOnBlur("12,5"));
        assertEquals(Money.centsToCurrencyText(123456L), Money.reformatOnBlur("1.234,56"));
    }
}
