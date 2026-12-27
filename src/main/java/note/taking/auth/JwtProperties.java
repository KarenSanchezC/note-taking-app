package note.taking.auth;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

@ConfigurationProperties("notes.jwt")
public record JwtProperties(String secret, Duration expiry) {

    static final int MIN_SECRET_BYTES = 32;

    public JwtProperties {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "JWT_SECRET must be set and be at least " + MIN_SECRET_BYTES + " bytes long");
        }
        if (expiry == null || expiry.isNegative() || expiry.isZero()) {
            throw new IllegalStateException("notes.jwt.expiry must be a positive duration");
        }
    }

    public byte[] secretBytes() {
        return secret.getBytes(StandardCharsets.UTF_8);
    }
}
