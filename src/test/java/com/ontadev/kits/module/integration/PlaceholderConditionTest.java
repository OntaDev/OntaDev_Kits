package com.ontadev.kits.module.integration;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlaceholderConditionTest {

    @Test
    void comparesNumbersWithoutRounding() {
        assertTrue(PlaceholderCondition.matches("%balance% >= 9007199254740993", token -> "9007199254740993"));
        assertTrue(PlaceholderCondition.matches("%balance% < -2.05", token -> "-2.051"));
        assertFalse(PlaceholderCondition.matches("%balance% > 10", token -> "NaN"));
    }

    @Test
    void exactTextComparisonsFailClosedWhenUnresolved() {
        assertTrue(PlaceholderCondition.matches("%group% == vip", token -> "vip"));
        assertFalse(PlaceholderCondition.matches("%group% == vip", token -> "VIP"));
        assertFalse(PlaceholderCondition.matches("%group% != vip", token -> token));
        assertFalse(PlaceholderCondition.matches("%group% != vip", token -> null));
    }

    @Test
    void rejectsMalformedExpressionsWithoutEvaluation() {
        assertFalse(PlaceholderCondition.matches("/op test", token -> { throw new AssertionError(token); }));
        assertFalse(PlaceholderCondition.matches("%group% = vip", token -> { throw new AssertionError(token); }));
    }
}
