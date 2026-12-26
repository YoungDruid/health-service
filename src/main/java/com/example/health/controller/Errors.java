package com.example.health.controller;

import org.slf4j.*;
import org.springframework.dao.DataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class Errors {
    private static final Logger log = LoggerFactory.getLogger(Errors.class);

    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class})
    public ResponseEntity<Void> invalid(Exception ex) {
        log.atWarn().addKeyValue("event", "validation_failed")
                .addKeyValue("exception", ex.getClass().getSimpleName()).log("Invalid request");
        return ResponseEntity.badRequest().build();
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<Void> database(DataAccessException ex) {
        log.atError().addKeyValue("event", "database_error")
                .addKeyValue("exception", ex.getClass().getSimpleName()).log("Database operation failed");
        return ResponseEntity.internalServerError().build();
    }
}
