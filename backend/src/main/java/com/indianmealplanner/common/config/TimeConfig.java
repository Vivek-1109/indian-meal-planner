package com.indianmealplanner.common.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Provides an injectable UTC clock for deterministic time handling and testing.
 */
@Configuration(proxyBeanMethods = false)
public class TimeConfig {

    @Bean
    public Clock systemUtcClock() {
        return Clock.systemUTC();
    }
}

