package com.yugo.routing.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

@RestControllerAdvice
public class RoutingExceptionHandler {

    @ExceptionHandler(NoRouteFoundException.class)
    public ResponseEntity<Map<String, String>> noRoute(NoRouteFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Map.of("error", "NO_PATH_FOUND", "message", e.getMessage()));
    }

    @ExceptionHandler(GraphNotReadyException.class)
    public ResponseEntity<Map<String, String>> graphNotReady(GraphNotReadyException e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of("error", "GRAPH_NOT_READY", "message", e.getMessage()));
    }
}
