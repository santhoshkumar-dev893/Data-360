package com.c360.security;

import java.time.Clock;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SessionConfig {
    @Bean
    public SessionTokenVerifier sessionTokenVerifier(SessionProperties props) {
        return new SessionTokenVerifier(props.secret(), Duration.ofSeconds(props.maxTtlSeconds()), Clock.systemUTC());
    }
}
