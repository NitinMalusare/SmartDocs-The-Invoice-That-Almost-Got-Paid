package com.nitin.invoicechecker.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Optional shared password (HTTP Basic, any username) so strangers cannot spend API credits on a
 * public demo. Disabled when APP_PASSWORD is empty. /health is always open for the host's checks.
 */
@Component
public class PasswordFilter extends OncePerRequestFilter {
    private final String password;

    public PasswordFilter(@Value("${app.password:}") String password) {
        this.password = password;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return password == null || password.isEmpty() || "/health".equals(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (passwordMatches(request.getHeader("Authorization"))) {
            chain.doFilter(request, response);
            return;
        }
        response.setHeader("WWW-Authenticate", "Basic realm=\"Invoice checker\"");
        response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Login required");
    }

    private boolean passwordMatches(String header) {
        if (header == null || !header.startsWith("Basic ")) {
            return false;
        }
        try {
            String decoded = new String(Base64.getDecoder().decode(header.substring(6)), StandardCharsets.UTF_8);
            int colon = decoded.indexOf(':');
            String supplied = colon < 0 ? "" : decoded.substring(colon + 1);
            // constant-time comparison
            return MessageDigest.isEqual(supplied.getBytes(StandardCharsets.UTF_8), password.getBytes(StandardCharsets.UTF_8));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
