package com.finpilot.ai.controller;

import com.finpilot.ai.analytics.WalletAnalyticsException;
import com.finpilot.ai.service.AiProviderUnavailableException;
import com.finpilot.ai.service.ChatProviderException;
import com.finpilot.ai.service.UnsafePromptException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.net.URI;
import jakarta.servlet.http.HttpServletRequest;

@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail validationError(MethodArgumentNotValidException exception, HttpServletRequest request) {
        String detail = exception.getBindingResult().getFieldErrors().stream()
                .findFirst().map(error -> error.getDefaultMessage()).orElse("Request validation failed");
        return problem(HttpStatus.BAD_REQUEST, detail, request);
    }

    @ExceptionHandler(UnsafePromptException.class)
    ProblemDetail unsafePrompt(UnsafePromptException exception, HttpServletRequest request) {
        return problem(HttpStatus.BAD_REQUEST, exception.getMessage(), request);
    }

    @ExceptionHandler(AiProviderUnavailableException.class)
    ProblemDetail providerUnavailable(AiProviderUnavailableException exception, HttpServletRequest request) {
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "AI chat is not configured. Check AI_PROVIDER and the selected model settings.", request);
    }

    @ExceptionHandler(ChatProviderException.class)
    ProblemDetail providerFailure(ChatProviderException exception, HttpServletRequest request) {
        return problem(HttpStatus.BAD_GATEWAY, "The AI provider did not respond in time or could not complete the request. Check that the selected model service is running, then try again.", request);
    }

    @ExceptionHandler(WalletAnalyticsException.class)
    ProblemDetail analyticsUnavailable(WalletAnalyticsException exception, HttpServletRequest request) {
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "Authenticated wallet analytics are temporarily unavailable. Please try again.", request);
    }

    private ProblemDetail problem(HttpStatus status, String detail, HttpServletRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(status.getReasonPhrase());
        problem.setInstance(URI.create(request.getRequestURI()));
        return problem;
    }
}
