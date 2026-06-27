package com.neobank.account.security;

import com.neobank.account.entity.Role;
import lombok.Getter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.Collection;
import java.util.List;

/**
 * Lightweight stand-in for a "logged in user" inside Account Service.
 *
 * Unlike Auth Service's `User` entity (which implements UserDetails and is
 * loaded from MySQL on every request), Account Service has NO users table.
 * It trusts the identity already verified by the API Gateway and carried in
 * X-User-Id / X-User-Role / X-User-Email headers. This class is just a typed
 * wrapper around those three header values for use with @AuthenticationPrincipal.
 */
@Getter
public class CurrentUserPrincipal {

    private final String userUuid;
    private final String email;
    private final Role role;

    public CurrentUserPrincipal(String userUuid, String email, Role role) {
        this.userUuid = userUuid;
        this.email = email;
        this.role = role;
    }

    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }
}
