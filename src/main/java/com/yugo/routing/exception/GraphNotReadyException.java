package com.yugo.routing.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
public class GraphNotReadyException extends RuntimeException {
    public GraphNotReadyException(String message) {
        super(message);
    }
}
