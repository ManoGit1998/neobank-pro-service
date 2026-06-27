package com.neobank.account.filter;

import com.neobank.account.entity.Role;
import com.neobank.account.security.CurrentUserPrincipal;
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
 * Replaces JwtAuthFilter here. Account Service does NOT parse JWTs at all —
 * that already happened once at the API Gateway. This filter simply reads the
 * X-User-Id / X-User-Role / X-User-Email headers the gateway attached after
 * successful JWT validation, and builds a Spring Security Authentication from
 * them so @PreAuthorize("hasRole('ADMIN')") and @AuthenticationPrincipal work
 * exactly like they do in Auth Service, with zero JWT-parsing duplication.
 *
 * Security depends entirely on this service being unreachable except through
 * the gateway in production (enforced via network policy / security groups —
 * see README "Production Notes").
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
                // Leave SecurityContext unauthenticated — request will be rejected downstream
                // by authorizeHttpRequests().anyRequest().authenticated()
            }
        }

        filterChain.doFilter(request, response);
    }
}
