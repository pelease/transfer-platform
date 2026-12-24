package com.transferplatform.account.exception;


import org.springframework.http.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {
    @ExceptionHandler(BusinessException.class)
    public ProblemDetail handleBusiness(BusinessException e) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(e.getErrorCode().getStatus(), e.getMessage());
        p.setProperty("code", e.getErrorCode());
        return p;
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException e,
                                                                  HttpHeaders httpHeaders,
                                                                  HttpStatusCode httpStatus,
                                                                  WebRequest request) {
        e.getBody().setProperty("code", ErrorCode.VALIDATION_ERROR);
        return super.handleMethodArgumentNotValid(e, httpHeaders, httpStatus, request);
    }
}
