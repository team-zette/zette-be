package com.zette.backend.global.exception;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.RequestDispatcher;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.web.error.ErrorAttributeOptions;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.ServletWebRequest;

class ApiErrorAttributesTest {

    private final ApiErrorAttributes errorAttributes = new ApiErrorAttributes();

    @Test
    void unhandledExceptionBecomesInternalErrorWithoutDetails() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(RequestDispatcher.ERROR_STATUS_CODE, 500);
        request.setAttribute(RequestDispatcher.ERROR_EXCEPTION, new IllegalStateException("DB password=secret"));

        Map<String, Object> attributes = attributesOf(request);

        assertThat(attributes).containsOnly(
                Map.entry("code", "INTERNAL_ERROR"),
                Map.entry("message", CommonErrorCode.INTERNAL_ERROR.message()));
    }

    @Test
    void unknownPathBecomesNotFound() {
        assertThat(attributesOf(requestWithStatus(404))).containsEntry("code", "NOT_FOUND");
    }

    @Test
    void badRequestBecomesInvalidRequest() {
        assertThat(attributesOf(requestWithStatus(400))).containsEntry("code", "INVALID_REQUEST");
    }

    @Test
    void otherClientErrorUsesHttpStatusName() {
        assertThat(attributesOf(requestWithStatus(405))).containsEntry("code", "METHOD_NOT_ALLOWED");
    }

    @Test
    void missingStatusIsTreatedAsInternalError() {
        assertThat(attributesOf(new MockHttpServletRequest())).containsEntry("code", "INTERNAL_ERROR");
    }

    private MockHttpServletRequest requestWithStatus(int status) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(RequestDispatcher.ERROR_STATUS_CODE, status);
        return request;
    }

    private Map<String, Object> attributesOf(MockHttpServletRequest request) {
        return errorAttributes.getErrorAttributes(new ServletWebRequest(request), ErrorAttributeOptions.defaults());
    }
}
