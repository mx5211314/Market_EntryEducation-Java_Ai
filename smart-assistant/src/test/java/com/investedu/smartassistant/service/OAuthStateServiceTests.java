package com.investedu.smartassistant.service;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;

class OAuthStateServiceTests {
    @Test
    void stateIsBoundToBrowserAndProviderAndCanOnlyBeUsedOnce() {
        OAuthStateService service = new OAuthStateService();
        MockHttpServletRequest browser = new MockHttpServletRequest();
        String state = service.issue("github", browser);
        assertFalse(service.consume("github", state, new MockHttpServletRequest()));
        assertFalse(service.consume("wechat", state, browser));
        assertTrue(service.consume("github", state, browser));
        assertFalse(service.consume("github", state, browser));
    }

    @Test
    void missingOrMismatchedStateIsRejected() {
        OAuthStateService service = new OAuthStateService();
        MockHttpServletRequest browser = new MockHttpServletRequest();
        service.issue("github", browser);
        assertFalse(service.consume("github", null, browser));
        String state = service.issue("github", browser);
        assertFalse(service.consume("github", "wrong", browser));
        assertFalse(service.consume("github", state, browser));
    }

    @Test
    void stateExpiresAfterTenMinutes() {
        Instant start = Instant.parse("2026-12-02T00:00:00Z");
        MockHttpServletRequest browser = new MockHttpServletRequest();
        String state = new OAuthStateService(Clock.fixed(start, ZoneOffset.UTC)).issue("github", browser);
        assertFalse(new OAuthStateService(Clock.fixed(start.plusSeconds(600), ZoneOffset.UTC))
                .consume("github", state, browser));
    }
}
