package com.neobank.account.security;

import org.springframework.security.core.annotation.AuthenticationPrincipal;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Semantic alias for @AuthenticationPrincipal CurrentUserPrincipal — controllers
 * read more clearly as `@CurrentUser CurrentUserPrincipal user` than repeating
 * the full Spring Security annotation everywhere. Functionally identical;
 * Spring resolves it the same way since it's meta-annotated with @AuthenticationPrincipal.
 */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
@AuthenticationPrincipal
public @interface CurrentUser {
}
