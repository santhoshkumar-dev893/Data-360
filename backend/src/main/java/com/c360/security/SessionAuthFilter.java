package com.c360.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Every /api call must carry a valid session token. The tenant comes from the verified token, not the URL:
 * <ul>
 *   <li>the {tenant} in the path must equal the token's org (403 WRONG_TENANT)</li>
 *   <li>/setup/** needs an admin profile (403 NOT_ADMIN)</li>
 *   <li>/customers/{id}/360 needs a token issued for that record (403 WRONG_RECORD)</li>
 * </ul>
 * Runs after {@link C360CorsFilter}, so refusals still carry CORS headers and the widget can read them.
 */
@Component
public class SessionAuthFilter extends OncePerRequestFilter implements Ordered {
    public static final String SESSION_ATTRIBUTE = "c360.session";

    private static final Logger log = LoggerFactory.getLogger(SessionAuthFilter.class);
    private static final Pattern TENANT_PATH = Pattern.compile("^/api/v1/tenants/([^/]+)(/.*)?$");
    private static final Pattern CUSTOMER_PATH = Pattern.compile("^/customers/([^/]+)/360$");

    private final SessionTokenVerifier verifier;
    private final SessionProperties props;

    public SessionAuthFilter(SessionTokenVerifier verifier, SessionProperties props) {
        this.verifier = verifier;
        this.props = props;
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 20;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !path(request).startsWith("/api/") || "OPTIONS".equalsIgnoreCase(request.getMethod());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header == null || !header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            deny(response, 401, "MISSING", "No session token was sent.");
            return;
        }

        SessionToken token;
        try {
            token = verifier.verify(header.substring(7).trim());
        } catch (TokenException e) {
            int status = "NOT_CONFIGURED".equals(e.code()) ? 503 : 401;
            log.info("Session token refused: {} on {} {}", e.code(), request.getMethod(), path(request));
            deny(response, status, e.code(), e.getMessage());
            return;
        }

        var tenantPath = TENANT_PATH.matcher(path(request));
        if (tenantPath.matches()) {
            String tenant = decode(tenantPath.group(1));
            String rest = tenantPath.group(2) == null ? "" : tenantPath.group(2);

            if (!tenant.equals(token.org())) {
                deny(response, 403, "WRONG_TENANT", "This session belongs to a different CRM org.");
                return;
            }
            if (rest.startsWith("/setup/") && !isAdmin(token)) {
                deny(response, 403, "NOT_ADMIN", "Only CRM administrators can run Customer 360 setup.");
                return;
            }
            var customerPath = CUSTOMER_PATH.matcher(rest);
            if (customerPath.matches() && !decode(customerPath.group(1)).equals(token.rid())) {
                deny(response, 403, "WRONG_RECORD", "This session was issued for a different record.");
                return;
            }
        }

        request.setAttribute(SESSION_ATTRIBUTE, token);
        chain.doFilter(request, response);
    }

    private boolean isAdmin(SessionToken token) {
        return props.adminProfiles() != null
                && props.adminProfiles().stream().anyMatch(p -> p.trim().equalsIgnoreCase(token.profile()));
    }

    private static String path(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String context = request.getContextPath();
        return context != null && !context.isEmpty() && uri.startsWith(context) ? uri.substring(context.length()) : uri;
    }

    private static String decode(String s) {
        return URLDecoder.decode(s, StandardCharsets.UTF_8);
    }

    private static void deny(HttpServletResponse response, int status, String code, String detail) throws IOException {
        response.setStatus(status);
        response.setContentType("application/problem+json");
        response.setCharacterEncoding("UTF-8");
        String title = status == 401 ? "Unauthorized" : status == 403 ? "Forbidden" : "Service Unavailable";
        response.getWriter().write("{\"type\":\"about:blank\",\"title\":\"" + title + "\",\"status\":" + status
                + ",\"code\":\"" + code + "\",\"detail\":\"" + detail.replace("\"", "'") + "\"}");
    }
}
