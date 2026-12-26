package com.projectx.projectx1.exceptions;

import jakarta.persistence.OptimisticLockException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.core.MethodParameter;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for HTTP error responses produced by {@link GlobalExceptionHandler}.
 */
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void validationHandlerReturnsFieldErrors() throws NoSuchMethodException {
        BeanPropertyBindingResult binding = new BeanPropertyBindingResult(new Object(), "request");
        binding.addError(new FieldError("request", "email", "Email is required"));
        MethodParameter parameter = new MethodParameter(
                getClass().getDeclaredMethod("dummy", String.class), 0);
        MethodArgumentNotValidException ex = new MethodArgumentNotValidException(parameter, binding);

        var response = handler.handleValidation(ex);

        assertEquals(400, response.getStatusCode().value());
        Map<?, ?> body = (Map<?, ?>) response.getBody();
        assertEquals("Validation failed", body.get("error"));
        assertTrue(((Map<?, ?>) body.get("fields")).containsKey("email"));
    }

    void dummy(String value) {
    }

    @Test
    void conflictAndIntegrityHandlersReturnConflictStatus() {
        var optimistic = handler.handleConflict(new OptimisticLockException("locked"));
        var integrity = handler.handleIntegrity(new DataIntegrityViolationException("duplicate"));
        assertEquals(409, optimistic.getStatusCode().value());
        assertEquals(409, integrity.getStatusCode().value());
    }

    @Test
    void badRequestHandlerUsesExceptionMessage() {
        var response = handler.handleBadRequest(new IllegalArgumentException("invalid value"));
        assertEquals(400, response.getStatusCode().value());
        assertEquals("invalid value", ((Map<?, ?>) response.getBody()).get("error"));
    }
}
