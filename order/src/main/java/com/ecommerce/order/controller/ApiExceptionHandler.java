package com.ecommerce.order.controller;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;

import java.util.Map;
import java.util.TreeMap;

/** Turns errors into answers that tell the client what went wrong. */
@Slf4j
@RestControllerAdvice
public class ApiExceptionHandler {

    /** Names the fields of a refused request that were wrong, and why. */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleInvalidRequest(MethodArgumentNotValidException exception) {
        Map<String, String> errors = new TreeMap<>();
        exception.getBindingResult().getFieldErrors()
                .forEach(error -> errors.put(error.getField(), error.getDefaultMessage()));

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "The request has invalid fields");
        problem.setProperty("errors", errors);
        return problem;
    }

    /** Product-service or user-service is down, hangs or fails: not the client's fault, and worth trying again later. */
    @ExceptionHandler({ResourceAccessException.class, HttpServerErrorException.class})
    public ProblemDetail handleUnavailableService(RestClientException exception) {
        log.error("A call to product-service or user-service failed", exception);
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "A service we need is not available right now, please try again later");
    }
}
