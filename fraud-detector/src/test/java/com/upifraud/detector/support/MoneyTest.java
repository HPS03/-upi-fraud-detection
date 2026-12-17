package com.upifraud.detector.support;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class MoneyTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "0|₹0", "999|₹999", "1000|₹1,000", "9999|₹9,999", "45000|₹45,000", "100000|₹1,00,000",
            "150000|₹1,50,000", "1234567|₹12,34,567", "123456789|₹12,34,56,789", "999.6|₹1,000"})
    void indianGrouping(double amount, String expected) {
        assertThat(Money.inr(amount)).isEqualTo(expected);
    }
}
