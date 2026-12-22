package com.daniel.presentation.viewmodel;

import com.daniel.core.domain.ledger.AdjustmentClassification;
import com.daniel.core.domain.ledger.LedgerException;
import com.daniel.core.domain.ledger.MovementKind;
import com.daniel.core.domain.ledger.MovementRequest;
import com.daniel.core.domain.ledger.PositionMode;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

/** Form state behind MovementDialog: one intent key per intention, recoverable on failure. */
class MovementFormTest {

    static final LocalDate D = LocalDate.of(2026, 1, 10);

    @Test
    void buyQuantity_buildsRequestWithExactDecimalPriceAndIntegerQuantity() {
        MovementForm f = MovementForm.buy(7L, PositionMode.QUANTITY);
        f.setDate(D);
        f.setQuantityText("10");
        f.setPriceText("20,005");
        f.setNote("  ");

        MovementRequest r = f.build();
        assertEquals(MovementKind.BUY, r.kind());
        assertEquals(7L, r.investmentTypeId());
        assertEquals(10L, r.quantity());
        assertEquals(new BigDecimal("20.005"), r.unitPrice(), "preço não arredondado a 2 casas");
        assertNull(r.amountCents());
        assertNull(r.note());
        assertEquals(f.intentKey(), r.intentKey());
    }

    @Test
    void fractionalQuantity_rejectedNamingField() {
        MovementForm f = MovementForm.sell(7L, PositionMode.QUANTITY);
        f.setDate(D);
        f.setQuantityText("1,5");
        f.setPriceText("10");
        LedgerException ex = assertThrows(LedgerException.class, f::build);
        assertEquals("quantity", ex.field());
    }

    @Test
    void valueMode_usesAmountOnly() {
        MovementForm f = MovementForm.sell(3L, PositionMode.VALUE);
        f.setDate(D);
        f.setAmountText("R$ 1.234,56");
        MovementRequest r = f.build();
        assertEquals(123_456L, r.amountCents());
        assertNull(r.quantity());
        assertNull(r.unitPrice());
    }

    @Test
    void deposit_requiresPositiveAmount() {
        MovementForm f = MovementForm.deposit();
        f.setDate(D);
        f.setAmountText("0");
        LedgerException ex = assertThrows(LedgerException.class, f::build);
        assertEquals("amount", ex.field());
    }

    @Test
    void adjustment_requiresClassificationAndReason_signedAmount() {
        MovementForm f = MovementForm.adjustCash();
        f.setDate(D);
        f.setAmountText("5,00");
        f.setOutflow(true);
        assertEquals("classification", assertThrows(LedgerException.class, f::build).field());
        f.setClassification(AdjustmentClassification.EXPENSE);
        assertEquals("reason", assertThrows(LedgerException.class, f::build).field());
        f.setReason("tarifa");
        MovementRequest r = f.build();
        assertEquals(-500L, r.amountCents());
        assertEquals(AdjustmentClassification.EXPENSE, r.classification());
    }

    @Test
    void positionAdjustment_signedQuantityAndCost() {
        MovementForm f = MovementForm.adjustPosition(9L, PositionMode.QUANTITY);
        f.setDate(D);
        f.setQuantityText("2");
        f.setAmountText("10");
        f.setOutflow(true);
        f.setClassification(AdjustmentClassification.CORRECTION);
        f.setReason("erro de digitação");
        MovementRequest r = f.build();
        assertEquals(-2L, r.quantity());
        assertEquals(-1_000L, r.amountCents());
        assertEquals(9L, r.investmentTypeId());
    }

    @Test
    void reversal_requiresReason_andLinksOriginal() {
        MovementForm f = MovementForm.reversal(42L);
        f.setDate(D);
        assertEquals("reason", assertThrows(LedgerException.class, f::build).field());
        f.setReason("duplicado");
        MovementRequest r = f.build();
        assertEquals(MovementKind.REVERSAL, r.kind());
        assertEquals(42L, r.reversesId());
    }

    @Test
    void intentKey_isStableAcrossFailedAttempt_andRenewsWhenContentChanges() {
        MovementForm f = MovementForm.deposit();
        f.setDate(D);
        f.setAmountText("100");
        String k1 = f.intentKey();
        MovementRequest first = f.build();
        f.markFailed();
        assertEquals(k1, f.intentKey(), "retentativa do mesmo conteúdo reutiliza a chave");
        assertEquals(first.payloadHash(), f.build().payloadHash());

        f.setAmountText("200");
        assertNotEquals(k1, f.intentKey(), "conteúdo novo é nova intenção");
    }

    @Test
    void submitting_disablesUntilSettled() {
        MovementForm f = MovementForm.deposit();
        assertFalse(f.submitting());
        f.markSubmitting();
        assertTrue(f.submitting());
        f.markFailed();
        assertFalse(f.submitting());
    }

    @Test
    void missingDate_rejected() {
        MovementForm f = MovementForm.deposit();
        f.setAmountText("1");
        assertEquals("date", assertThrows(LedgerException.class, f::build).field());
    }

    // ── typed numbers: a dot every three digits is a thousands separator ────

    private static final String NOT_A_NUMBER = "Digite só números, como 1.234,56.";

    /** Every movement that writes typed money to the ledger, each reduced to the value it would write. */
    private static Map<String, Function<String, String>> writers() {
        Map<String, Function<String, String>> writers = new LinkedHashMap<>();
        writers.put("deposit", text -> amount(MovementForm.deposit(), text));
        writers.put("withdrawal", text -> amount(MovementForm.withdrawal(), text));
        writers.put("buy by value", text -> amount(MovementForm.buy(7L, PositionMode.VALUE), text));
        writers.put("sell by value", text -> amount(MovementForm.sell(7L, PositionMode.VALUE), text));
        writers.put("cash adjustment", text -> {
            MovementForm f = MovementForm.adjustCash();
            f.setClassification(AdjustmentClassification.CORRECTION);
            f.setReason("conferência");
            return amount(f, text);
        });
        writers.put("buy price", text -> price(MovementForm.buy(7L, PositionMode.QUANTITY), text));
        writers.put("sell price", text -> price(MovementForm.sell(7L, PositionMode.QUANTITY), text));
        writers.put("opening cost", text -> {
            try {
                return MovementFormAccess.parse(text).toPlainString();
            } catch (LedgerException e) {
                return e.field() + ": " + e.getMessage();
            }
        });
        return writers;
    }

    private static String amount(MovementForm f, String text) {
        f.setDate(D);
        f.setAmountText(text);
        try {
            return String.valueOf(f.build().amountCents());
        } catch (LedgerException e) {
            return e.field() + ": " + e.getMessage();
        }
    }

    private static String price(MovementForm f, String text) {
        f.setDate(D);
        f.setQuantityText("1");
        f.setPriceText(text);
        try {
            return f.build().unitPrice().toPlainString();
        } catch (LedgerException e) {
            return e.field() + ": " + e.getMessage();
        }
    }

    @Test
    void thousandsDot_isNeverReadAsADecimalMark() {
        List<String> wrong = new ArrayList<>();
        writers().forEach((name, write) -> {
            String expected = name.endsWith("price") || name.equals("opening cost") ? "1500" : "150000";
            String got = write.apply("1.500");
            if (!got.equals(expected)) wrong.add(name + " -> " + got + ", expected " + expected);
        });
        assertEquals(List.of(), wrong);
    }

    @Test
    void refusedText_raisesTheFieldErrorInsteadOfWritingAnotherNumber() {
        List<String> wrong = new ArrayList<>();
        writers().forEach((name, write) -> {
            String field = name.endsWith("price") ? "unitPrice" : "amount";
            for (String text : List.of("1,234.56", "1.234.56", "0.500", "1e3", "+5", "12,", "12 50")) {
                String got = write.apply(text);
                if (!got.equals(field + ": " + NOT_A_NUMBER)) wrong.add(name + " '" + text + "' -> " + got);
            }
        });
        assertEquals(List.of(), wrong);
    }

    @Test
    void price_keepsEveryTypedDecimalPlace_andCurrencyMarkAloneIsEmpty() {
        assertEquals("20.005", price(MovementForm.buy(7L, PositionMode.QUANTITY), "R$ 20,005"));
        assertEquals("1500.125", price(MovementForm.buy(7L, PositionMode.QUANTITY), "1.500,125"));
        assertEquals("unitPrice: informe o preço unitário", price(MovementForm.buy(7L, PositionMode.QUANTITY), "R$"));
        assertEquals("amount: informe o valor", amount(MovementForm.deposit(), "R$\u00a0"));
    }
}
