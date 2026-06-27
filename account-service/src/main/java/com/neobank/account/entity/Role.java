package com.neobank.account.entity;

/**
 * Mirrors the Role enum in Auth Service. Kept separate (not a shared library)
 * deliberately — each microservice owns its own model, even if the values
 * happen to align today. A shared "common" module across services is a classic
 * coupling trap; duplication here is the lesser evil.
 */
public enum Role {
    ADMIN,
    MANAGER,
    CUSTOMER
}
