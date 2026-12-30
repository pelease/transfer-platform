package com.transferplatform.account.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ErrorCode {
    INVALID_AMOUNT(HttpStatus.BAD_REQUEST),
    INSUFFICIENT_FUNDS(HttpStatus.UNPROCESSABLE_CONTENT),
    ACCOUNT_NOT_ACTIVE(HttpStatus.UNPROCESSABLE_CONTENT),
    ACCOUNT_NOT_BLOCKED(HttpStatus.UNPROCESSABLE_CONTENT),
    ACCOUNT_HAS_BALANCE(HttpStatus.UNPROCESSABLE_CONTENT),
    ACCOUNT_NOT_FOUND(HttpStatus.NOT_FOUND),
    REFERENCE_CONFLICT(HttpStatus.CONFLICT),
    UNBALANCED_TRANSACTION(HttpStatus.UNPROCESSABLE_CONTENT),
    INVALID_AMOUNT_PRECISION(HttpStatus.BAD_REQUEST),
    CURRENCY_MISMATCH(HttpStatus.UNPROCESSABLE_CONTENT),
    VALIDATION_ERROR(HttpStatus.BAD_REQUEST),
    TRANSACTION_NOT_FOUND(HttpStatus.NOT_FOUND),
    ALREADY_REVERSED(HttpStatus.CONFLICT),
    REVERSAL_NOT_ALLOWED(HttpStatus.UNPROCESSABLE_CONTENT);

    private final HttpStatus status;
}
