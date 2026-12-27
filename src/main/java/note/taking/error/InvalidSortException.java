package note.taking.error;

import lombok.Getter;

import java.util.Collection;

@Getter
public class InvalidSortException extends RuntimeException {

    private final String property;

    public InvalidSortException(String property, Collection<String> allowed) {
        super("Cannot sort by \"" + property + "\". Allowed: " + String.join(", ", allowed));
        this.property = property;
    }
}
