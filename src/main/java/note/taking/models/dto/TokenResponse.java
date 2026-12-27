package note.taking.models.dto;

import java.time.Instant;

public record TokenResponse(String token, Instant expiresAt) {

    @Override
    public String toString() {
        return "TokenResponse[token=****, expiresAt=" + expiresAt + "]";
    }
}
