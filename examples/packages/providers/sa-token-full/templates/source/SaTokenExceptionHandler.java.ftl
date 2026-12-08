package ${project.packageName}.auth;

import cn.dev33.satoken.exception.NotLoginException;
import cn.dev33.satoken.exception.NotPermissionException;
import cn.dev33.satoken.exception.NotRoleException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Maps Sa-Token authorization failures to proper HTTP status codes and safe messages. */
@RestControllerAdvice
public class SaTokenExceptionHandler {

    @ExceptionHandler(NotLoginException.class)
    public ProblemDetail handleNotLogin(NotLoginException exception) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.UNAUTHORIZED, "Authentication is required.");
        problem.setTitle("UNAUTHORIZED");
        return problem;
    }

    @ExceptionHandler({NotPermissionException.class, NotRoleException.class})
    public ProblemDetail handleForbidden(RuntimeException exception) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.FORBIDDEN, "You are not allowed to perform this operation.");
        problem.setTitle("FORBIDDEN");
        return problem;
    }
}