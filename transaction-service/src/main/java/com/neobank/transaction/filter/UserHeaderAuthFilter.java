package com.neobank.transaction.filter;

import com.neobank.transaction.entity.Role;
import com.neobank.transaction.security.CurrentUserPrincipal;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Identical pattern to Account Service: trusts X-User-Id/X-User-Role/X-User-Email
 * headers injected by the API Gateway after JWT validation. See Account Service's
 * UserHeaderAuthFilter for the full rationale.
 */
@Component
@Slf4j
public class UserHeaderAuthFilter extends OncePerRequestFilter {

    private static final String USER_ID_HEADER = "X-User-Id";
    private static final String USER_ROLE_HEADER = "X-User-Role";
    private static final String USER_EMAIL_HEADER = "X-User-Email";

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain
    ) throws ServletException, IOException {

        String userUuid = request.getHeader(USER_ID_HEADER);
        String roleHeader = request.getHeader(USER_ROLE_HEADER);
        String email = request.getHeader(USER_EMAIL_HEADER);

        if (userUuid != null && roleHeader != null) {
            try {
                Role role = Role.valueOf(roleHeader);
                CurrentUserPrincipal principal = new CurrentUserPrincipal(userUuid, email, role);

                UsernamePasswordAuthenticationToken authToken =
                        new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());

                SecurityContextHolder.getContext().setAuthentication(authToken);
            } catch (IllegalArgumentException e) {
                log.warn("Received unknown role header value: {}", roleHeader);
            }
        }

        filterChain.doFilter(request, response);
    }
}
