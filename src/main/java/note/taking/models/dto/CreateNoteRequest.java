package note.taking.models.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import tools.jackson.databind.JsonNode;

public record CreateNoteRequest(JsonNode content) {

    @JsonIgnore
    @AssertTrue(message = "content is required")
    public boolean isContentPresent() {
        return content != null && !content.isNull();
    }
}
