package note.taking.error;

import note.taking.auth.AuthController;
import note.taking.auth.SecurityConfig;
import note.taking.models.dto.LoginRequest;
import note.taking.note.NoteController;
import note.taking.services.AuthService;
import note.taking.services.NoteService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Steps 7 and 8: every error becomes a ProblemDetail response with the right status,
 * and writes exactly one plain-English log line (WARN for 4xx, ERROR + stack trace for 5xx).
 */
@WebMvcTest(controllers = {NoteController.class, AuthController.class},
        properties = "notes.jwt.secret=test-only-secret-that-is-at-least-32-bytes-long")
@Import(SecurityConfig.class)
@ExtendWith(OutputCaptureExtension.class)
class ErrorHandlingTest {

    private static final UUID ID = UUID.fromString("3f6c1e2a-8b7d-4c1a-9f0e-2d5b6a7c8e9f");
    private static final String SECRET_CONTENT = "TOP-SECRET-NOTE-CONTENT";

    @Autowired MockMvc mvc;
    @Autowired JwtEncoder jwtEncoder;
    @MockitoBean NoteService noteService;
    @MockitoBean AuthService authService;

    // ---------- 413 content too large ----------

    @Test
    void oversizedContentOnUpdate(CapturedOutput output) throws Exception {
        when(noteService.update(eq("karen"), eq(ID), any()))
                .thenThrow(new ContentTooLargeException("karen", ID, 6_500_000, 5_242_880));

        mvc.perform(putNote("karen"))
                .andExpect(status().isContentTooLarge())
                .andExpect(header().string("Content-Type", MediaType.APPLICATION_PROBLEM_JSON_VALUE))
                .andExpect(jsonPath("$.status").value(413))
                .andExpect(jsonPath("$.detail").value("Note content is 6.2 MB, bigger than the 5 MB limit"));

        assertLoggedOnce(output, "WARN",
                "User \"karen\" submitted content for note \"" + ID + "\" that is 6.2 MB, bigger than the 5 MB limit");
        assertThat(output.getOut()).doesNotContain(SECRET_CONTENT);
    }

    @Test
    void oversizedContentOnCreateHasNoIdYet(CapturedOutput output) throws Exception {
        when(noteService.create(eq("karen"), any()))
                .thenThrow(new ContentTooLargeException("karen", null, 6_500_000, 5_242_880));

        mvc.perform(post("/api/notes").with(jwt().jwt(j -> j.subject("karen")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\": \"" + SECRET_CONTENT + "\"}"))
                .andExpect(status().isContentTooLarge());

        assertLoggedOnce(output, "WARN",
                "User \"karen\" tried to create a note with content of 6.2 MB, bigger than the 5 MB limit");
        assertThat(output.getOut()).doesNotContain(SECRET_CONTENT);
    }

    @Test
    void oneByteOverLimitShowsExactBytes(CapturedOutput output) throws Exception {
        when(noteService.create(eq("karen"), any()))
                .thenThrow(new ContentTooLargeException("karen", null, 5_242_881, 5_242_880));

        mvc.perform(post("/api/notes").with(jwt().jwt(j -> j.subject("karen")))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\": 1}"))
                .andExpect(status().isContentTooLarge());

        assertLoggedOnce(output, "WARN",
                "content of 5,242,881 bytes, bigger than the 5,242,880 bytes limit");
    }

    // ---------- 404 not found ----------

    @Test
    void readMissingNote(CapturedOutput output) throws Exception {
        when(noteService.get(ID)).thenThrow(new NoteNotFoundException(ID));

        mvc.perform(get("/api/notes/" + ID).with(jwt().jwt(j -> j.subject("karen"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Note " + ID + " not found"));

        assertLoggedOnce(output, "WARN", "User \"karen\" tried to read note \"" + ID + "\" but it does not exist");
    }

    @Test
    void deleteMissingNote(CapturedOutput output) throws Exception {
        doThrow(new NoteNotFoundException(ID)).when(noteService).delete(ID);

        mvc.perform(delete("/api/notes/" + ID).with(jwt().jwt(j -> j.subject("karen"))))
                .andExpect(status().isNotFound());

        assertLoggedOnce(output, "WARN", "User \"karen\" tried to delete note \"" + ID + "\" but it does not exist");
    }

    // ---------- 409 conflicts ----------

    @Test
    void staleVersion(CapturedOutput output) throws Exception {
        when(noteService.update(eq("alex"), eq(ID), any()))
                .thenThrow(new VersionConflictException("alex", ID, 2, 3));

        mvc.perform(putNote("alex")).andExpect(status().isConflict());

        assertLoggedOnce(output, "WARN", "User \"alex\" tried to update note \"" + ID
                + "\" using version 2, but the note is already at version 3 (someone else saved first)");
    }

    @Test
    void simultaneousSaveCaughtByDatabase(CapturedOutput output) throws Exception {
        when(noteService.update(eq("alex"), eq(ID), any()))
                .thenThrow(new ObjectOptimisticLockingFailureException("Note", ID));

        mvc.perform(putNote("alex")).andExpect(status().isConflict());

        assertLoggedOnce(output, "WARN", "User \"alex\" tried to update note \"" + ID
                + "\" but someone else saved a change at the same moment");
    }

    @Test
    void usernameTaken(CapturedOutput output) throws Exception {
        doThrow(new UsernameTakenException("karen")).when(authService).register(any());

        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\": \"karen\", \"password\": \"correct-horse\"}"))
                .andExpect(status().isConflict());

        assertLoggedOnce(output, "WARN", "Someone tried to register username \"karen\" but it is already taken");
        assertThat(output.getOut()).doesNotContain("correct-horse");
    }

    // ---------- 400 bad requests ----------

    @Test
    void missingContent(CapturedOutput output) throws Exception {
        mvc.perform(post("/api/notes").with(jwt().jwt(j -> j.subject("karen")))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("content is required"));

        assertLoggedOnce(output, "WARN", "User \"karen\" sent an invalid request to create a note: content is required");
    }

    @Test
    void malformedJson(CapturedOutput output) throws Exception {
        mvc.perform(post("/api/notes").with(jwt().jwt(j -> j.subject("karen")))
                        .contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest());

        assertLoggedOnce(output, "WARN",
                "User \"karen\" sent an invalid request to create a note: body is missing or is not valid JSON");
    }

    @Test
    void malformedId(CapturedOutput output) throws Exception {
        mvc.perform(get("/api/notes/abc123").with(jwt().jwt(j -> j.subject("karen"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("\"abc123\" is not a valid note id"));

        assertLoggedOnce(output, "WARN", "User \"karen\" requested note \"abc123\", which is not a valid id");
    }

    @Test
    void invalidSort(CapturedOutput output) throws Exception {
        when(noteService.list(any())).thenThrow(new InvalidSortException("content", java.util.List.of("updatedAt")));

        mvc.perform(get("/api/notes?sort=content").with(jwt().jwt(j -> j.subject("karen"))))
                .andExpect(status().isBadRequest());

        assertLoggedOnce(output, "WARN", "User \"karen\" tried to list notes sorted by \"content\", which is not allowed");
    }

    @Test
    void invalidRegistrationIsLoggedWithoutPassword(CapturedOutput output) throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\": \"k\", \"password\": \"short\"}"))
                .andExpect(status().isBadRequest());

        assertLoggedOnce(output, "WARN", "User \"anonymous\" sent an invalid request to register: "
                + "password must be 8-72 characters, username must be 3-50 characters");
        assertThat(output.getOut()).doesNotContain("\"short\"");
    }

    // ---------- 401 unauthorized ----------

    @Test
    void failedLogin(CapturedOutput output) throws Exception {
        when(authService.login(any(LoginRequest.class))).thenThrow(new LoginFailedException("karen"));

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\": \"karen\", \"password\": \"my-real-password\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Wrong username or password"));

        assertLoggedOnce(output, "WARN", "Login failed for username \"karen\": wrong username or password");
        assertThat(output.getOut()).doesNotContain("my-real-password");
    }

    @Test
    void missingToken(CapturedOutput output) throws Exception {
        mvc.perform(delete("/api/notes/" + ID))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", org.hamcrest.Matchers.startsWith("Bearer")))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.detail").value("No login token was sent"));

        assertLoggedOnce(output, "WARN", "Request to DELETE /api/notes/" + ID + " was rejected: no login token was sent");
    }

    @Test
    void expiredToken(CapturedOutput output) throws Exception {
        Instant twoHoursAgo = Instant.now().minus(Duration.ofHours(2));
        String expired = jwtEncoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(),
                JwtClaimsSet.builder().subject("karen").issuedAt(twoHoursAgo)
                        .expiresAt(twoHoursAgo.plus(Duration.ofHours(1))).build())).getTokenValue();

        mvc.perform(delete("/api/notes/" + ID).header("Authorization", "Bearer " + expired))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Login token expired"));

        assertLoggedOnce(output, "WARN", "Request to DELETE /api/notes/" + ID + " was rejected: login token expired");
        assertThat(output.getOut()).doesNotContain(expired);
    }

    @Test
    void garbageToken(CapturedOutput output) throws Exception {
        mvc.perform(get("/api/notes").header("Authorization", "Bearer not-a-real-token"))
                .andExpect(status().isUnauthorized());

        assertLoggedOnce(output, "WARN", "Request to GET /api/notes was rejected: login token is invalid");
        assertThat(output.getOut()).doesNotContain("not-a-real-token");
    }

    // ---------- 500 unexpected ----------

    @Test
    void unexpectedFailureLogsErrorWithStackTraceButHidesDetailsFromClient(CapturedOutput output) throws Exception {
        when(noteService.update(eq("karen"), eq(ID), any()))
                .thenThrow(new IllegalStateException("database connection refused"));

        mvc.perform(putNote("karen"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.detail").value("An unexpected error occurred"));

        assertLoggedOnce(output, "ERROR", "User \"karen\" tried to update note \"" + ID
                + "\" and the server failed unexpectedly: database connection refused");
        assertThat(output.getOut()).contains("java.lang.IllegalStateException: database connection refused")
                .contains("\tat ");
        assertThat(output.getOut()).doesNotContain(SECRET_CONTENT);
    }

    // ---------- helpers ----------

    private MockHttpServletRequestBuilder putNote(String user) {
        return put("/api/notes/" + ID).with(jwt().jwt(j -> j.subject(user)))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"content\": \"" + SECRET_CONTENT + "\", \"version\": 0}");
    }

    /** The message appears exactly once in the log, on a line at the given level. */
    private static void assertLoggedOnce(CapturedOutput output, String level, String message) {
        String out = output.getOut();
        assertThat(count(out, message)).as("times logged: " + message).isEqualTo(1);
        String line = out.lines().filter(l -> l.contains(message)).findFirst().orElseThrow();
        assertThat(line).contains(level);
        // No other WARN/ERROR lines from our error handling for this request.
        long ourLines = out.lines()
                .filter(l -> l.contains("GlobalExceptionHandler") || l.contains("LoggingAuthenticationEntryPoint"))
                .filter(l -> l.contains("WARN") || l.contains("ERROR"))
                .count();
        assertThat(ourLines).as("error log lines written").isEqualTo(1);
    }

    private static int count(String haystack, String needle) {
        int count = 0;
        for (int i = haystack.indexOf(needle); i >= 0; i = haystack.indexOf(needle, i + 1)) {
            count++;
        }
        return count;
    }
}
