package com.aerospace.inventory_service.exception;

public class ExportControlAccessDeniedException extends RuntimeException {
    public ExportControlAccessDeniedException(String message) {
        super(message);
    }
}
