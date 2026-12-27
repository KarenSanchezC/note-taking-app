package note.taking.models.dto;

import note.taking.models.Note;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.UUID;

public record NoteResponse(
        UUID id,
        String author,
        String lastModifiedBy,
        Instant createdAt,
        Instant updatedAt,
        JsonNode content,
        Long version
) {
    public static NoteResponse from(Note note) {
        return new NoteResponse(
                note.getId(),
                note.getAuthor(),
                note.getLastModifiedBy(),
                note.getCreatedAt(),
                note.getUpdatedAt(),
                note.getContent(),
                note.getVersion());
    }
}
