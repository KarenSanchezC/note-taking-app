package note.taking.error;

import lombok.Getter;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

import java.util.UUID;

/** The client tried to update a note using an out-of-date version: someone else saved first. */
@Getter
@ResponseStatus(HttpStatus.CONFLICT)
public class VersionConflictException extends RuntimeException {

    private final String username;
    private final UUID noteId;
    private final long requestedVersion;
    private final long currentVersion;

    public VersionConflictException(String username, UUID noteId, long requestedVersion, long currentVersion) {
        super("Note " + noteId + " is at version " + currentVersion + ", not " + requestedVersion);
        this.username = username;
        this.noteId = noteId;
        this.requestedVersion = requestedVersion;
        this.currentVersion = currentVersion;
    }
}
