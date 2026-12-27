package note.taking.error;

import lombok.Getter;

import java.util.UUID;

@Getter
public class NoteNotFoundException extends RuntimeException {

    private final UUID noteId;

    public NoteNotFoundException(UUID noteId) {
        super("Note " + noteId + " not found");
        this.noteId = noteId;
    }
}
