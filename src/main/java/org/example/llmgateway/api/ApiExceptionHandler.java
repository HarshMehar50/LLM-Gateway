package org.example.llmgateway.api;

import java.util.stream.Collectors;
import org.example.llmgateway.auth.NotFoundException;
import org.example.llmgateway.auth.UnauthorizedException;
import org.example.llmgateway.limit.RateLimitExceededException;
import org.example.llmgateway.provider.ProviderException;
import org.example.llmgateway.provider.UnknownModelException;
import org.example.llmgateway.resilience.ChatFailedException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import tools.jackson.databind.exc.InvalidFormatException;
import tools.jackson.databind.exc.UnrecognizedPropertyException;

/** Turns failures into RFC 9457 problem responses. */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler
    ProblemDetail handle(UnknownModelException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler
    ResponseEntity<ProblemDetail> handle(UnauthorizedException e) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
                .body(ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, e.getMessage()));
    }

    @ExceptionHandler
    ResponseEntity<ProblemDetail> handle(RateLimitExceededException e) {
        // The header takes whole seconds. Round up, so that a caller who waits that long gets through.
        long seconds = e.retryAfter().plusMillis(999).toSeconds();
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(seconds))
                .body(ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, e.getMessage()));
    }

    @ExceptionHandler
    ProblemDetail handle(NotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler
    ProblemDetail handle(DuplicateKeyException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "That name is already taken");
    }

    @ExceptionHandler
    ProblemDetail handle(DataAccessResourceFailureException e) {
        logger.error("The database is not reachable", e);
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, "The gateway's database is down");
    }

    @ExceptionHandler
    ResponseEntity<ProblemDetail> handle(ChatFailedException failed) {
        ProviderException e = failed.failure();
        HttpStatus status = switch (e.kind()) {
            case INVALID_REQUEST -> HttpStatus.BAD_REQUEST;
            case TIMEOUT -> HttpStatus.GATEWAY_TIMEOUT;
            // Not 429: that would tell callers that they are the ones sending too much.
            case RATE_LIMITED -> HttpStatus.SERVICE_UNAVAILABLE;
            case UNAVAILABLE, MISCONFIGURED -> HttpStatus.BAD_GATEWAY;
        };
        var response = ResponseEntity.status(status);
        e.retryAfter().ifPresent(wait -> response.header(HttpHeaders.RETRY_AFTER, String.valueOf(wait.toSeconds())));
        return response.body(ProblemDetail.forStatusAndDetail(status, e.getMessage()));
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException e,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        String detail = e.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField().equals("endingWithUserMessage")
                        ? error.getDefaultMessage()
                        : error.getField() + " " + error.getDefaultMessage())
                .sorted()
                .collect(Collectors.joining("; "));
        return handleExceptionInternal(e, ProblemDetail.forStatusAndDetail(status, detail), headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException e,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        String detail = switch (e.getCause()) {
            case UnrecognizedPropertyException unknown -> "Unknown field '%s'".formatted(unknown.getPropertyName());
            case InvalidFormatException invalid -> "Invalid value '%s' for field '%s'"
                    .formatted(invalid.getValue(), invalid.getPath().getLast().getPropertyName());
            case null, default -> "The request body is not valid JSON for this endpoint";
        };
        return handleExceptionInternal(e, ProblemDetail.forStatusAndDetail(status, detail), headers, status, request);
    }
}
