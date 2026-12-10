package com.zette.backend.domain.integration.calendar;

import java.time.Duration;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.stereotype.Component;

@Component
public class GoogleCalendarClient {

    private static final String TOKEN_URL = "https://oauth2.googleapis.com/token";
    private static final String CALENDAR_API_URL = "https://www.googleapis.com/calendar/v3";
    private static final ParameterizedTypeReference<Map<String, Object>> MAP_TYPE = new ParameterizedTypeReference<>() {};

    private final RestClient restClient = RestClient.create();
    private final String clientId;
    private final String clientSecret;

    public GoogleCalendarClient(
            @Value("${spring.security.oauth2.client.registration.google.client-id:}") String clientId,
            @Value("${spring.security.oauth2.client.registration.google.client-secret:}") String clientSecret) {
        this.clientId = clientId;
        this.clientSecret = clientSecret;
    }

    public TokenResponse exchangeCode(String code, String redirectUri) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("code", code);
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
        form.add("redirect_uri", redirectUri);
        form.add("grant_type", "authorization_code");
        return tokenRequest(form);
    }

    public TokenResponse refreshAccessToken(String refreshToken) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("refresh_token", refreshToken);
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
        form.add("grant_type", "refresh_token");
        return tokenRequest(form);
    }

    public String createEvent(String accessToken, String calendarId, Map<String, Object> event) {
        Map<String, Object> response = restClient.post()
                .uri(CALENDAR_API_URL + "/calendars/{calendarId}/events", calendarId)
                .headers(headers -> headers.setBearerAuth(accessToken))
                .contentType(MediaType.APPLICATION_JSON)
                .body(event)
                .retrieve()
                .body(MAP_TYPE);
        return eventId(response);
    }

    public void updateEvent(String accessToken, String calendarId, String eventId, Map<String, Object> event) {
        restClient.put()
                .uri(CALENDAR_API_URL + "/calendars/{calendarId}/events/{eventId}", calendarId, eventId)
                .headers(headers -> headers.setBearerAuth(accessToken))
                .contentType(MediaType.APPLICATION_JSON)
                .body(event)
                .retrieve()
                .toBodilessEntity();
    }

    public boolean verifyEvent(String accessToken, String calendarId, String eventId) {
        Map<String, Object> response = restClient.get()
                .uri(CALENDAR_API_URL + "/calendars/{calendarId}/events/{eventId}", calendarId, eventId)
                .headers(headers -> headers.setBearerAuth(accessToken))
                .retrieve()
                .body(MAP_TYPE);
        return !"cancelled".equals(stringValue(response, "status"));
    }

    private TokenResponse tokenRequest(MultiValueMap<String, String> form) {
        Map<String, Object> response = restClient.post()
                .uri(TOKEN_URL)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(MAP_TYPE);
        String accessToken = stringValue(response, "access_token");
        if (accessToken == null) {
            throw new RestClientResponseException("Google token response did not contain access_token", 502, "Bad Gateway", null, null, null);
        }
        return new TokenResponse(
                accessToken,
                stringValue(response, "refresh_token"),
                longValue(response, "expires_in"));
    }

    private String eventId(Map<String, Object> response) {
        String eventId = stringValue(response, "id");
        if (eventId == null) {
            throw new RestClientResponseException("Google event response did not contain id", 502, "Bad Gateway", null, null, null);
        }
        return eventId;
    }

    private static String stringValue(Map<String, Object> values, String key) {
        Object value = values == null ? null : values.get(key);
        return value == null ? null : String.valueOf(value);
    }

    private static long longValue(Map<String, Object> values, String key) {
        Object value = values == null ? null : values.get(key);
        return value instanceof Number number ? number.longValue() : Long.parseLong(String.valueOf(value));
    }

    public record TokenResponse(String accessToken, String refreshToken, long expiresInSeconds) {
        public Duration expiresIn() {
            return Duration.ofSeconds(expiresInSeconds);
        }
    }
}
