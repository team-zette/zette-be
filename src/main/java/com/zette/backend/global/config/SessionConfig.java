package com.zette.backend.global.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.session.jdbc.config.annotation.web.http.EnableJdbcHttpSession;

@Configuration
@EnableJdbcHttpSession(
        maxInactiveIntervalInSeconds = 8 * 60 * 60,
        tableName = "SPRING_SESSION")
public class SessionConfig {
}
