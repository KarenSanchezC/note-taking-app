package note.taking.error;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.web.AuthenticationEntryPoint;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
public class LoggingAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final AuthenticationEntryPoint bearer = new BearerTokenAuthenticationEntryPoint();
    private final ObjectMapper objectMapper;

    public LoggingAuthenticationEntryPoint(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException e)
            throws IOException, ServletException {
        String reason = reason(request, e);
        log.warn("Request to {} {} was rejected: {}", request.getMethod(), request.getRequestURI(), reason);

        bearer.commence(request, response, e); // sets 401 + WWW-Authenticate

        // Same fields as the ProblemDetail bodies from GlobalExceptionHandler.
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("detail", capitalize(reason));
        body.put("status", HttpStatus.UNAUTHORIZED.value());
        body.put("title", HttpStatus.UNAUTHORIZED.getReasonPhrase());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), body);
    }

    private static String reason(HttpServletRequest request, AuthenticationException e) {
        if (e instanceof InvalidBearerTokenException) {
            String message = e.getMessage() == null ? "" : e.getMessage().toLowerCase();
            return message.contains("expired") ? "login token expired" : "login token is invalid";
        }
        if (request.getHeader("Authorization") == null) {
            return "no login token was sent";
        }
        return "login token is invalid";
    }

    private static String capitalize(String s) {
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
