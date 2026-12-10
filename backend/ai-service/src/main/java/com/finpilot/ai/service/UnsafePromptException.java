package com.finpilot.ai.service;

public class UnsafePromptException extends RuntimeException {
    public UnsafePromptException(String message) {
        super(message);
    }
}
