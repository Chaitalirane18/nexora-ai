package com.nexora.sales;

import com.nexora.common.ApiException;
import java.math.BigDecimal;
import java.math.RoundingMode;

/** Order arithmetic. Discount is applied before tax; all money is rounded half-up to 2 decimals. */
public record Totals(BigDecimal subtotal, BigDecimal taxAmount, BigDecimal total) {
    public static Totals of(BigDecimal subtotal, BigDecimal discount, BigDecimal taxRate) {
        if (discount.compareTo(subtotal) > 0) throw ApiException.bad("Discount cannot exceed the subtotal");
        BigDecimal taxable = subtotal.subtract(discount);
        BigDecimal tax = taxable.multiply(taxRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        return new Totals(subtotal.setScale(2, RoundingMode.HALF_UP), tax, taxable.add(tax).setScale(2, RoundingMode.HALF_UP));
    }
}
