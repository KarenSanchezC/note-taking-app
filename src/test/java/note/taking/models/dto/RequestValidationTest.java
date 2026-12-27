package note.taking.models.dto;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class RequestValidationTest {

    private static ValidatorFactory factory;
    private static Validator validator;
    private final ObjectMapper json = JsonMapper.builder().build();

    @BeforeAll
    static void setUpValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        factory.close();
    }

    // --- CreateNoteRequest ---

    @Test
    void createWithContentIsValid() {
        assertThat(validate("{\"content\": {\"title\": \"Groceries\"}}", CreateNoteRequest.class)).isEmpty();
    }

    @Test
    void createWithMissingContentIsInvalid() {
        assertThat(messages(validate("{}", CreateNoteRequest.class))).containsExactly("content is required");
    }

    @Test
    void createWithExplicitNullContentIsInvalid() {
        assertThat(messages(validate("{\"content\": null}", CreateNoteRequest.class)))
                .containsExactly("content is required");
    }

    @Test
    void createIgnoresAuthorFieldFromClient() {
        CreateNoteRequest request = json.readValue(
                "{\"author\": \"someone-else\", \"content\": {\"a\": 1}}", CreateNoteRequest.class);
        assertThat(request.content().get("a").asInt()).isEqualTo(1);
        assertThat(validator.validate(request)).isEmpty();
    }

    // --- UpdateNoteRequest ---

    @Test
    void updateWithContentAndVersionIsValid() {
        assertThat(validate("{\"content\": [1, 2, 3], \"version\": 0}", UpdateNoteRequest.class)).isEmpty();
    }

    @Test
    void updateWithoutVersionIsInvalid() {
        assertThat(messages(validate("{\"content\": {}}", UpdateNoteRequest.class)))
                .containsExactly("version is required");
    }

    @Test
    void updateWithoutContentIsInvalid() {
        assertThat(messages(validate("{\"version\": 0}", UpdateNoteRequest.class)))
                .containsExactly("content is required");
    }

    // --- RegisterRequest ---

    @Test
    void validRegistration() {
        assertThat(validator.validate(new RegisterRequest("karen.s-1", "correct-horse"))).isEmpty();
    }

    @Test
    void registrationRejectsShortUsernameAndPassword() {
        assertThat(messages(validator.validate(new RegisterRequest("ka", "short"))))
                .containsExactlyInAnyOrder("username must be 3-50 characters", "password must be 8-72 characters");
    }

    @Test
    void registrationRejectsUnsafeUsernameCharacters() {
        assertThat(messages(validator.validate(new RegisterRequest("karen\"; drop", "correct-horse"))))
                .containsExactly("username may only contain letters, digits, '.', '_' and '-'");
    }

    @Test
    void registrationRejectsPasswordOver72Characters() {
        assertThat(messages(validator.validate(new RegisterRequest("karen", "x".repeat(73)))))
                .containsExactly("password must be 8-72 characters");
    }

    // --- LoginRequest ---

    @Test
    void loginRequiresUsernameAndPassword() {
        assertThat(messages(validator.validate(new LoginRequest("", ""))))
                .containsExactlyInAnyOrder("username is required", "password is required");
    }

    @Test
    void passwordsNeverAppearInToString() {
        assertThat(new LoginRequest("karen", "secret-pass").toString()).doesNotContain("secret-pass");
        assertThat(new RegisterRequest("karen", "secret-pass").toString()).doesNotContain("secret-pass");
        assertThat(new TokenResponse("eyJ.secret.token", null).toString()).doesNotContain("eyJ.secret.token");
    }

    private <T> Set<ConstraintViolation<T>> validate(String body, Class<T> type) {
        return validator.validate(json.readValue(body, type));
    }

    private static Set<String> messages(Set<? extends ConstraintViolation<?>> violations) {
        return violations.stream().map(ConstraintViolation::getMessage)
                .collect(java.util.stream.Collectors.toSet());
    }
}
