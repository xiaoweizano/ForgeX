package ${project.packageName}.auth;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Maps Spring Security authorization failures to proper HTTP status codes and safe messages. */
@RestControllerAdvice
public class SpringSecurityExceptionHandler {

    @ExceptionHandler(AuthenticationException.class)
    public ProblemDetail handleNotAuthenticated(AuthenticationException exception) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.UNAUTHORIZED, "Authentication is required.");
        problem.setTitle("UNAUTHORIZED");
        return problem;
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail handleForbidden(AccessDeniedException exception) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.FORBIDDEN, "You are not allowed to perform this operation.");
        problem.setTitle("FORBIDDEN");
        return problem;
    }
}
