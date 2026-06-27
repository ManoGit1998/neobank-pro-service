package com.neobank.loan;

import com.neobank.loan.util.EmiCalculator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

@DisplayName("EmiCalculator Unit Tests")
class EmiCalculatorTest {

    private final EmiCalculator emiCalculator = new EmiCalculator();

    @Test
    @DisplayName("Known reference value: 100000 principal, 10% annual rate, 12 months ≈ 8792 EMI")
    void calculateEmi_knownReferenceValue_matchesExpected() {
        // Verified against the standard reducing-balance EMI formula:
        // P=100000, annual rate=10%, n=12 -> monthly rate r=0.008333...
        // EMI = P*r*(1+r)^n / ((1+r)^n - 1) ≈ 8791.59
        BigDecimal emi = emiCalculator.calculateEmi(
                new BigDecimal("100000"), new BigDecimal("10"), 12
        );

        assertThat(emi.doubleValue()).isCloseTo(8791.59, within(1.0));
    }

    @Test
    @DisplayName("Higher principal scales EMI proportionally for the same rate and tenure")
    void calculateEmi_higherPrincipal_scalesProportionally() {
        BigDecimal emiSmall = emiCalculator.calculateEmi(new BigDecimal("100000"), new BigDecimal("10"), 12);
        BigDecimal emiDouble = emiCalculator.calculateEmi(new BigDecimal("200000"), new BigDecimal("10"), 12);

        // EMI formula is linear in principal — doubling P should almost exactly double the EMI
        assertThat(emiDouble.doubleValue()).isCloseTo(emiSmall.doubleValue() * 2, within(1.0));
    }

    @Test
    @DisplayName("Longer tenure reduces EMI for the same principal and rate")
    void calculateEmi_longerTenure_reducesEmi() {
        BigDecimal emiShort = emiCalculator.calculateEmi(new BigDecimal("100000"), new BigDecimal("10"), 12);
        BigDecimal emiLong = emiCalculator.calculateEmi(new BigDecimal("100000"), new BigDecimal("10"), 60);

        assertThat(emiLong).isLessThan(emiShort);
    }

    @Test
    @DisplayName("Zero interest rate: EMI is simply principal divided evenly across tenure")
    void calculateEmi_zeroInterest_isEvenDivision() {
        BigDecimal emi = emiCalculator.calculateEmi(new BigDecimal("120000"), BigDecimal.ZERO, 12);
        assertThat(emi).isEqualByComparingTo(new BigDecimal("10000.00"));
    }

    @Test
    @DisplayName("EMI result is always positive for valid positive inputs")
    void calculateEmi_validInputs_alwaysPositive() {
        BigDecimal emi = emiCalculator.calculateEmi(new BigDecimal("50000"), new BigDecimal("12.5"), 24);
        assertThat(emi).isGreaterThan(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("Total repayment (EMI * tenure) exceeds principal — proves interest is actually being charged")
    void calculateEmi_totalRepayment_exceedsPrincipal() {
        BigDecimal principal = new BigDecimal("50000");
        BigDecimal emi = emiCalculator.calculateEmi(principal, new BigDecimal("12.5"), 24);

        BigDecimal totalRepayment = emi.multiply(BigDecimal.valueOf(24));
        assertThat(totalRepayment).isGreaterThan(principal);
    }
}
