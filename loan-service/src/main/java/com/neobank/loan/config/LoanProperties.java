package com.neobank.loan.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.Map;

/**
 * Type-safe binding for the app.loan.* properties in application.yml.
 * Preferred over @Value("#{${app.loan.interest-rate-percent}}") SpEL
 * injection — @ConfigurationProperties is validated at startup (fails fast
 * with a clear error if the YAML structure doesn't match), is easier to unit
 * test (just instantiate and set fields, no Spring context needed), and
 * avoids SpEL's more fragile string-based syntax for binding nested maps.
 */
@Configuration
@ConfigurationProperties(prefix = "app.loan")
@Data
public class LoanProperties {

    private Map<String, Double> interestRatePercent;
    private int maxTenureMonths;
}
