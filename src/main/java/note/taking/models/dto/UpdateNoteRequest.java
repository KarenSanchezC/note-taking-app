package note.taking.models.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import tools.jackson.databind.JsonNode;

public record UpdateNoteRequest(
        JsonNode content,
        @NotNull(message = "version is required")
        Long version
) {
    @JsonIgnore
    @AssertTrue(message = "content is required")
    public boolean isContentPresent() {
        return content != null && !content.isNull();
    }
}
