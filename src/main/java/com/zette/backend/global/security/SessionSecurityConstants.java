package com.zette.backend.global.security;

import java.time.Duration;

public final class SessionSecurityConstants {

    public static final String AUTHENTICATED_AT_ATTRIBUTE = "zette.authenticated-at";
    public static final String ABSOLUTE_EXPIRES_AT_ATTRIBUTE = "zette.absolute-expires-at";
    public static final String USER_ID_ATTRIBUTE = "zette.user-id";
    public static final Duration ABSOLUTE_SESSION_TIMEOUT = Duration.ofHours(8);

    private SessionSecurityConstants() {
    }
}
