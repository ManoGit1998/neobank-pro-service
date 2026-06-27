package com.neobank.loan.util;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * Standard reducing-balance EMI formula:
 *
 *   EMI = P * r * (1+r)^n / ((1+r)^n - 1)
 *
 * where:
 *   P = principal loan amount
 *   r = monthly interest rate (annual rate / 12 / 100)
 *   n = tenure in months
 *
 * Uses BigDecimal throughout — never double/float for money math, since
 * binary floating point cannot represent most decimal fractions exactly
 * (e.g. 0.1 + 0.2 != 0.3 in IEEE 754), which is unacceptable for financial
 * calculations even at the EMI-display level.
 */
@Component
public class EmiCalculator {

    private static final MathContext MC = new MathContext(20, RoundingMode.HALF_UP);

    public BigDecimal calculateEmi(BigDecimal principal, BigDecimal annualRatePercent, int tenureMonths) {
        if (annualRatePercent.compareTo(BigDecimal.ZERO) == 0) {
            // Zero-interest edge case: EMI is just principal divided evenly.
            return principal.divide(BigDecimal.valueOf(tenureMonths), 2, RoundingMode.HALF_UP);
        }

        BigDecimal monthlyRate = annualRatePercent
                .divide(BigDecimal.valueOf(12), MC)
                .divide(BigDecimal.valueOf(100), MC);

        BigDecimal onePlusR = BigDecimal.ONE.add(monthlyRate);
        BigDecimal onePlusRPowN = onePlusR.pow(tenureMonths, MC);

        BigDecimal numerator = principal.multiply(monthlyRate, MC).multiply(onePlusRPowN, MC);
        BigDecimal denominator = onePlusRPowN.subtract(BigDecimal.ONE, MC);

        return numerator.divide(denominator, 2, RoundingMode.HALF_UP);
    }
}
