package com.cineswift.common;

import com.cineswift.auth.api.exception.InvalidCredentialsException;
import com.cineswift.common.exception.ConflictException;
import com.cineswift.common.exception.ErrorCode;
import com.cineswift.common.exception.ErrorResponse;
import com.cineswift.common.exception.GlobalExceptionHandler;
import com.cineswift.common.exception.ResourceNotFoundException;
import com.cineswift.theatre.api.exception.DuplicateResourceException;
import com.cineswift.theatre.api.exception.TheatreAccessDeniedException;
import com.cineswift.user.api.exception.DuplicateEmailException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GlobalExceptionHandlerTest {

    private GlobalExceptionHandler exceptionHandler;

    @BeforeEach
    void setUp() {
        exceptionHandler = new GlobalExceptionHandler();
    }

    @Test
    @DisplayName("handleDuplicateEmail returns 409 CONFLICT with USER_EMAIL_ALREADY_EXISTS")
    void handleDuplicateEmail() {
        ResponseEntity<ErrorResponse> response = exceptionHandler.handleDuplicateEmail(new DuplicateEmailException("test@example.com"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().code()).isEqualTo(ErrorCode.USER_EMAIL_ALREADY_EXISTS);
        assertThat(response.getBody().message()).contains("already exists");
    }

    @Test
    @DisplayName("handleConflict returns 409 CONFLICT with CONFLICT error code")
    void handleConflict() {
        ResponseEntity<ErrorResponse> response = exceptionHandler.handleConflict(new ConflictException("Conflict details"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().code()).isEqualTo(ErrorCode.CONFLICT);
        assertThat(response.getBody().message()).isEqualTo("Conflict details");

        ResponseEntity<ErrorResponse> dupResource = exceptionHandler.handleConflict(new DuplicateResourceException("Duplicate item"));
        assertThat(dupResource.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(dupResource.getBody().code()).isEqualTo(ErrorCode.CONFLICT);
    }

    @Test
    @DisplayName("handleResourceNotFound returns 404 NOT_FOUND with RESOURCE_NOT_FOUND")
    void handleResourceNotFound() {
        ResponseEntity<ErrorResponse> response = exceptionHandler.handleResourceNotFound(new ResourceNotFoundException("Not found"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().code()).isEqualTo(ErrorCode.RESOURCE_NOT_FOUND);
        assertThat(response.getBody().message()).isEqualTo("Not found");
    }

    @Test
    @DisplayName("handleTheatreAccessDenied returns 403 FORBIDDEN with ACCESS_DENIED")
    void handleTheatreAccessDenied() {
        ResponseEntity<ErrorResponse> response = exceptionHandler.handleTheatreAccessDenied(new TheatreAccessDeniedException("Denied"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().code()).isEqualTo(ErrorCode.ACCESS_DENIED);
        assertThat(response.getBody().message()).isEqualTo("Denied");
    }

    @Test
    @DisplayName("handleBadRequestExceptions returns 400 BAD_REQUEST with VALIDATION_ERROR")
    void handleBadRequestExceptions() {
        ResponseEntity<ErrorResponse> response1 = exceptionHandler.handleBadRequestExceptions(new IllegalArgumentException("Illegal arg"));
        assertThat(response1.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response1.getBody().code()).isEqualTo(ErrorCode.VALIDATION_ERROR);
        assertThat(response1.getBody().message()).isEqualTo("Illegal arg");

        ResponseEntity<ErrorResponse> response2 = exceptionHandler.handleBadRequestExceptions(new IllegalStateException("Illegal state"));
        assertThat(response2.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response2.getBody().code()).isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    @Test
    @DisplayName("handleInvalidCredentials returns 401 UNAUTHORIZED with AUTH_INVALID_CREDENTIALS")
    void handleInvalidCredentials() {
        ResponseEntity<ErrorResponse> response = exceptionHandler.handleInvalidCredentials(new InvalidCredentialsException());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().code()).isEqualTo(ErrorCode.AUTH_INVALID_CREDENTIALS);
        assertThat(response.getBody().message()).isEqualTo("Invalid email or password");
    }

    @Test
    @DisplayName("handleValidation returns 400 BAD_REQUEST with field error details")
    void handleValidation() {
        MethodArgumentNotValidException ex = mock(MethodArgumentNotValidException.class);
        BindingResult bindingResult = mock(BindingResult.class);
        FieldError fieldError = new FieldError("objectName", "fieldName", "Must not be empty");

        when(ex.getBindingResult()).thenReturn(bindingResult);
        when(bindingResult.getFieldErrors()).thenReturn(List.of(fieldError));

        ResponseEntity<ErrorResponse> response = exceptionHandler.handleValidation(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().code()).isEqualTo(ErrorCode.VALIDATION_ERROR);
        assertThat(response.getBody().message()).isEqualTo("Must not be empty");
        assertThat(response.getBody().details()).containsExactly("Must not be empty");
    }

    @Test
    @DisplayName("handleMalformedRequest returns 400 BAD_REQUEST with MALFORMED_REQUEST")
    void handleMalformedRequest() {
        HttpMessageNotReadableException ex = mock(HttpMessageNotReadableException.class);
        when(ex.getMessage()).thenReturn("Invalid JSON syntax");

        ResponseEntity<ErrorResponse> response = exceptionHandler.handleMalformedRequest(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().code()).isEqualTo(ErrorCode.MALFORMED_REQUEST);
        assertThat(response.getBody().message()).isEqualTo("Malformed JSON request body");
    }

    @Test
    @DisplayName("handleGenericException returns 500 INTERNAL_SERVER_ERROR with INTERNAL_SERVER_ERROR")
    void handleGenericException() {
        ResponseEntity<ErrorResponse> response = exceptionHandler.handleGenericException(new RuntimeException("Unexpected error"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().code()).isEqualTo(ErrorCode.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody().message()).isEqualTo("An unexpected internal error occurred");
    }
}

