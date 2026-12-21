package com.c360.web;

import com.c360.common.CustomerNotFoundException;
import com.c360.engine.SetupRequiredException;
import com.c360.security.ApiAccessException;
import com.c360.zoho.CrmUpstreamException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ApiErrors {
    @ExceptionHandler(CustomerNotFoundException.class)
    ProblemDetail notFound(CustomerNotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(SetupRequiredException.class)
    ProblemDetail setupRequired(SetupRequiredException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }

    @ExceptionHandler(ApiAccessException.class)
    ProblemDetail access(ApiAccessException e) {
        return ProblemDetail.forStatusAndDetail(e.status(), e.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ProblemDetail bad(IllegalArgumentException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    /** Zoho's own refusals keep their meaning; anything else upstream is a bad gateway. Messages never carry Zoho's text. */
    @ExceptionHandler(CrmUpstreamException.class)
    ProblemDetail upstream(CrmUpstreamException e) {
        return switch (e.kind()) {
            case NO_PERMISSION -> ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN,
                    "The CRM connection is not allowed to read this data.");
            case RATE_LIMITED -> ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS,
                    "The CRM is busy. Try again in a moment.");
            case TIMEOUT, ERROR -> ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY,
                    "The CRM could not be reached. Try again later.");
        };
    }
}
