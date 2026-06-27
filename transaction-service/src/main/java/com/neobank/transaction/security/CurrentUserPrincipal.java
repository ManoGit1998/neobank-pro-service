package com.neobank.transaction.security;

import com.neobank.transaction.entity.Role;
import lombok.Getter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.Collection;
import java.util.List;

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
