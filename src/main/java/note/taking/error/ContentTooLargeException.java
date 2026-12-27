package note.taking.error;

import lombok.Getter;

import java.util.UUID;

@Getter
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
