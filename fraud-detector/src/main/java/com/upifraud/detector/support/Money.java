package com.upifraud.detector.support;

import java.math.BigDecimal;

/**
 * Formats rupee amounts with Indian digit grouping: ₹1,50,000, not ₹150,000.
 * Written by hand because java.text.DecimalFormat only supports a fixed
 * group size: Indian grouping is 3 digits, then 2, 2, 2...
 */
public final class Money {

    private Money() {
    }

    public static String inr(double amount) {
        long rupees = Math.round(Math.abs(amount));
        String digits = Long.toString(rupees);
        StringBuilder out = new StringBuilder();
        int len = digits.length();
        if (len <= 3) {
            out.append(digits);
        } else {
            String head = digits.substring(0, len - 3);
            for (int i = 0; i < head.length(); i++) {
                if (i > 0 && (head.length() - i) % 2 == 0) {
                    out.append(',');
                }
                out.append(head.charAt(i));
            }
            out.append(',').append(digits, len - 3, len);
        }
        return (amount < 0 ? "-₹" : "₹") + out;
    }

    public static String inr(BigDecimal amount) {
        return inr(amount.doubleValue());
    }
}
