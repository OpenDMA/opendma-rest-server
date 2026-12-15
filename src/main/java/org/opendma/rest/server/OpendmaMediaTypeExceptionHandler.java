package org.opendma.rest.server;


import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import javax.servlet.http.HttpServletRequest;

@RestControllerAdvice
public class OpendmaMediaTypeExceptionHandler {

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<byte[]> unsupportedMediaType(HttpMediaTypeNotSupportedException ex,
            HttpServletRequest request) throws HttpMediaTypeNotSupportedException {
        // A consumes mismatch is reported before Spring selects the OpenDMA controller.
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if ("POST".equals(request.getMethod()) && path.matches("/opendma/search(?:/[^/]+)?/?")) {
            return OpendmaProblem.unsupportedMediaType().toResponse();
        }
        throw ex;
    }
}
