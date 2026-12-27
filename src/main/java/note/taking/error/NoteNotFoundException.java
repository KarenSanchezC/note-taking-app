package note.taking.error;

import lombok.Getter;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

import java.util.UUID;

@Getter
@ResponseStatus(HttpStatus.NOT_FOUND)
public class NoteNotFoundException extends RuntimeException {

    private final UUID noteId;

    public NoteNotFoundException(UUID noteId) {
        super("Note " + noteId + " not found");
        this.noteId = noteId;
    }
}
