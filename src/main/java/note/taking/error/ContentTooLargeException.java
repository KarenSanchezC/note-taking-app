package note.taking.error;

import lombok.Getter;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

import java.util.UUID;

@Getter
@ResponseStatus(HttpStatus.CONTENT_TOO_LARGE)
public class ContentTooLargeException extends RuntimeException {

    private final String username;
    private final UUID noteId;
    private final long actualBytes;
    private final long limitBytes;

    public ContentTooLargeException(String username, UUID noteId, long actualBytes, long limitBytes) {
        super("Note content is " + actualBytes + " bytes, bigger than the " + limitBytes + " byte limit");
        this.username = username;
        this.noteId = noteId;
        this.actualBytes = actualBytes;
        this.limitBytes = limitBytes;
    }
}
