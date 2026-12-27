package note.taking.error;

import lombok.Getter;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

import java.util.Collection;

@Getter
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class InvalidSortException extends RuntimeException {

    private final String property;

    public InvalidSortException(String property, Collection<String> allowed) {
        super("Cannot sort by \"" + property + "\". Allowed: " + String.join(", ", allowed));
        this.property = property;
    }
}
