package note.taking.error;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.beans.TypeMismatchException;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.stream.Collectors;

/**
 * Turns every exception into an RFC 9457 {@link ProblemDetail} response and writes exactly
 * one plain-English log line for it: who did what, to which note, and why it failed.
 *
 * <p>Client errors (4xx) are logged at WARN without a stack trace; server errors (5xx) at
 * ERROR with one. Passwords, tokens and note content are never logged.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    // ---------- our own exceptions ----------

    @ExceptionHandler(NoteNotFoundException.class)
    ProblemDetail noteNotFound(NoteNotFoundException e, HttpServletRequest request) {
        log.warn("{} tried to {} but it does not exist", LogFormat.who(), LogFormat.action(request));
        return problem(HttpStatus.NOT_FOUND, "Note " + e.getNoteId() + " not found");
    }

    @ExceptionHandler(ContentTooLargeException.class)
    ProblemDetail contentTooLarge(ContentTooLargeException e) {
        String[] size = LogFormat.sizeVersusLimit(e.getActualBytes(), e.getLimitBytes());
        if (e.getNoteId() == null) {
            log.warn("User \"{}\" tried to create a note with content of {}, bigger than the {} limit",
                    e.getUsername(), size[0], size[1]);
        } else {
            log.warn("User \"{}\" submitted content for note \"{}\" that is {}, bigger than the {} limit",
                    e.getUsername(), e.getNoteId(), size[0], size[1]);
        }
        return problem(HttpStatus.CONTENT_TOO_LARGE,
                "Note content is " + size[0] + ", bigger than the " + size[1] + " limit");
    }

    @ExceptionHandler(VersionConflictException.class)
    ProblemDetail versionConflict(VersionConflictException e) {
        log.warn("User \"{}\" tried to update note \"{}\" using version {}, but the note is already at version {} "
                        + "(someone else saved first)",
                e.getUsername(), e.getNoteId(), e.getRequestedVersion(), e.getCurrentVersion());
        return problem(HttpStatus.CONFLICT, "Note was changed by someone else (now at version "
                + e.getCurrentVersion() + "). Reload it and try again.");
    }

    /** Two saves landed at the same instant; Hibernate's @Version check caught the second one. */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    ProblemDetail concurrentUpdate(OptimisticLockingFailureException e, HttpServletRequest request) {
        log.warn("{} tried to {} but someone else saved a change at the same moment",
                LogFormat.who(), LogFormat.action(request));
        return problem(HttpStatus.CONFLICT, "Note was changed by someone else. Reload it and try again.");
    }

    @ExceptionHandler(InvalidSortException.class)
    ProblemDetail invalidSort(InvalidSortException e, HttpServletRequest request) {
        log.warn("{} tried to {} sorted by \"{}\", which is not allowed",
                LogFormat.who(), LogFormat.action(request), e.getProperty());
        return problem(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(UsernameTakenException.class)
    ProblemDetail usernameTaken(UsernameTakenException e) {
        log.warn("Someone tried to register username \"{}\" but it is already taken", e.getUsername());
        return problem(HttpStatus.CONFLICT, "Username \"" + e.getUsername() + "\" is already taken");
    }

    @ExceptionHandler(LoginFailedException.class)
    ProblemDetail loginFailed(LoginFailedException e) {
        log.warn("Login failed for username \"{}\": wrong username or password", e.getUsername());
        return problem(HttpStatus.UNAUTHORIZED, LoginFailedException.MESSAGE);
    }

    /** Anything we didn't anticipate: log the full stack trace, but don't leak internals to the client. */
    @ExceptionHandler(Exception.class)
    ProblemDetail unexpected(Exception e, HttpServletRequest request) {
        log.error("{} tried to {} and the server failed unexpectedly: {}",
                LogFormat.who(), LogFormat.action(request), summarize(e), e);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred");
    }

    // ---------- Spring MVC's built-in exceptions ----------

    /** Bean Validation failures on a request body, e.g. missing content. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException e, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        String reasons = e.getBindingResult().getAllErrors().stream()
                .map(GlobalExceptionHandler::message)
                .sorted()
                .collect(Collectors.joining(", "));
        log.warn("{} sent an invalid request to {}: {}", LogFormat.who(), LogFormat.action(servlet(request)), reasons);
        return ResponseEntity.badRequest().body(problem(HttpStatus.BAD_REQUEST, reasons));
    }

    /** Body is missing or isn't valid JSON. */
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException e, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        log.warn("{} sent an invalid request to {}: body is missing or is not valid JSON",
                LogFormat.who(), LogFormat.action(servlet(request)));
        return ResponseEntity.badRequest().body(problem(HttpStatus.BAD_REQUEST, "Request body is missing or is not valid JSON"));
    }

    /** A path variable couldn't be converted, e.g. /api/notes/abc123 isn't a UUID. */
    @Override
    protected ResponseEntity<Object> handleTypeMismatch(
            TypeMismatchException e, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        if ("id".equals(e.getPropertyName())) {
            log.warn("{} requested note \"{}\", which is not a valid id", LogFormat.who(), e.getValue());
            return ResponseEntity.badRequest().body(problem(HttpStatus.BAD_REQUEST, "\"" + e.getValue() + "\" is not a valid note id"));
        }
        log.warn("{} sent an invalid request to {}: \"{}\" is not a valid value for {}",
                LogFormat.who(), LogFormat.action(servlet(request)), e.getValue(), e.getPropertyName());
        return ResponseEntity.badRequest().body(problem(HttpStatus.BAD_REQUEST,
                "\"" + e.getValue() + "\" is not a valid value for " + e.getPropertyName()));
    }

    /**
     * Every other built-in Spring MVC error (unknown path, wrong HTTP method, unsupported
     * content type, ...) passes through here. The overrides above don't call it, so each
     * error is logged exactly once.
     */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception e, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        String reason = (body instanceof ProblemDetail pd && pd.getDetail() != null) ? pd.getDetail() : summarize(e);
        if (status.is5xxServerError()) {
            log.error("{} tried to {} and the server failed: {}",
                    LogFormat.who(), LogFormat.action(servlet(request)), reason, e);
        } else {
            log.warn("{} tried to {} but it was rejected ({}): {}",
                    LogFormat.who(), LogFormat.action(servlet(request)), status.value(), reason);
        }
        return super.handleExceptionInternal(e, body, headers, status, request);
    }

    // ---------- helpers ----------

    private static ProblemDetail problem(HttpStatus status, String detail) {
        return ProblemDetail.forStatusAndDetail(status, detail);
    }

    private static String message(ObjectError error) {
        if (error instanceof FieldError field && field.getDefaultMessage() == null) {
            return field.getField() + " is invalid";
        }
        return error.getDefaultMessage();
    }

    private static HttpServletRequest servlet(WebRequest request) {
        return ((NativeWebRequest) request).getNativeRequest(HttpServletRequest.class);
    }

    /** One-line summary for the log; the full detail is in the stack trace. */
    private static String summarize(Throwable e) {
        String message = e.getMessage();
        if (message == null || message.isBlank()) {
            return e.getClass().getSimpleName();
        }
        String firstLine = message.lines().findFirst().orElse(message);
        return firstLine.length() > 200 ? firstLine.substring(0, 200) + "..." : firstLine;
    }
}
