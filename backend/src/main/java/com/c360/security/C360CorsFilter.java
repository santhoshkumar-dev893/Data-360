package com.c360.security;

import com.c360.config.C360Properties;
import java.util.List;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

/**
 * CORS for the widget origins, as a servlet filter that runs before {@link SessionAuthFilter}.
 * Preflight requests are answered here and never reach the auth filter; refusals from the auth filter
 * still carry CORS headers. This replaces the old Spring MVC CORS mapping, so headers are never added twice.
 */
@Component
public class C360CorsFilter extends CorsFilter implements Ordered {

    public C360CorsFilter(C360Properties props) {
        super(source(props));
    }

    private static UrlBasedCorsConfigurationSource source(C360Properties props) {
        var config = new CorsConfiguration();
        config.setAllowedOriginPatterns(props.allowedOrigins());
        config.setAllowedMethods(List.of("GET", "POST", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept"));
        config.setMaxAge(3600L);
        var source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 10;
    }
}
