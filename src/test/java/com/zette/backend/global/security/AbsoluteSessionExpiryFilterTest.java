package com.zette.backend.global.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

class AbsoluteSessionExpiryFilterTest {

    @Test
    void invalidatesSessionAtAbsoluteExpiry() throws Exception {
        Instant now = Instant.parse("2026-12-09T09:00:00Z");
        AbsoluteSessionExpiryFilter filter = new AbsoluteSessionExpiryFilter(Clock.fixed(now, ZoneOffset.UTC));
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpSession session = (MockHttpSession) request.getSession();
        session.setAttribute(
                SessionSecurityConstants.ABSOLUTE_EXPIRES_AT_ATTRIBUTE, now.toEpochMilli());
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertThat(session.isInvalid()).isTrue();
    }

    @Test
    void keepsSessionBeforeAbsoluteExpiry() throws Exception {
        Instant now = Instant.parse("2026-12-09T08:59:59Z");
        AbsoluteSessionExpiryFilter filter = new AbsoluteSessionExpiryFilter(Clock.fixed(now, ZoneOffset.UTC));
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpSession session = (MockHttpSession) request.getSession();
        session.setAttribute(
                SessionSecurityConstants.ABSOLUTE_EXPIRES_AT_ATTRIBUTE,
                now.plusSeconds(1).toEpochMilli());
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertThat(session.isInvalid()).isFalse();
    }
}
