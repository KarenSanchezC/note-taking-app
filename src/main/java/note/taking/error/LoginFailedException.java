package note.taking.error;

import lombok.Getter;
import org.springframework.security.authentication.BadCredentialsException;

@Getter
public class LoginFailedException extends BadCredentialsException {

    public static final String MESSAGE = "Wrong username or password";

    private final String username;

    public LoginFailedException(String username) {
        super(MESSAGE);
        this.username = username;
    }
}
