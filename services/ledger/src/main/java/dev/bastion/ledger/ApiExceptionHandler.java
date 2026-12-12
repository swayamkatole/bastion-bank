package dev.bastion.ledger;

import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {
    @ExceptionHandler(AccountNotFoundException.class)
    ProblemDetail notFound(AccountNotFoundException e) {
        return problem(404, e);
    }

    @ExceptionHandler(InsufficientFundsException.class)
    ProblemDetail noFunds(InsufficientFundsException e) {
        return problem(422, e);
    }

    @ExceptionHandler(IdempotencyConflictException.class)
    ProblemDetail conflict(IdempotencyConflictException e) {
        return problem(409, e);
    }

    @ExceptionHandler({MissingIdempotencyKeyException.class, IllegalArgumentException.class})
    ProblemDetail badRequest(RuntimeException e) {
        return problem(400, e);
    }

    private ProblemDetail problem(int status, Exception e) {
        ProblemDetail detail = ProblemDetail.forStatus(status);
        detail.setDetail(e.getMessage());
        return detail;
    }
}
