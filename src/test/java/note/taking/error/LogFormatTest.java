package note.taking.error;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import static org.assertj.core.api.Assertions.assertThat;

class LogFormatTest {

    private static final String ID = "3f6c1e2a-8b7d-4c1a-9f0e-2d5b6a7c8e9f";

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void describesEachEndpoint() {
        assertThat(action("POST", "/api/notes")).isEqualTo("create a note");
        assertThat(action("GET", "/api/notes")).isEqualTo("list notes");
        assertThat(action("GET", "/api/notes/" + ID)).isEqualTo("read note \"" + ID + "\"");
        assertThat(action("PUT", "/api/notes/" + ID)).isEqualTo("update note \"" + ID + "\"");
        assertThat(action("DELETE", "/api/notes/" + ID)).isEqualTo("delete note \"" + ID + "\"");
        assertThat(action("POST", "/api/auth/register")).isEqualTo("register");
        assertThat(action("POST", "/api/auth/login")).isEqualTo("log in");
        assertThat(action("PATCH", "/api/other")).isEqualTo("call PATCH /api/other");
    }

    @Test
    void whoIsTheTokenUsername() {
        Jwt jwt = Jwt.withTokenValue("t").header("alg", "HS256").subject("karen").build();
        SecurityContextHolder.getContext().setAuthentication(
                new JwtAuthenticationToken(jwt, AuthorityUtils.NO_AUTHORITIES));

        assertThat(LogFormat.who()).isEqualTo("User \"karen\"");
    }

    @Test
    void whoIsAnonymousWhenNotLoggedIn() {
        assertThat(LogFormat.who()).isEqualTo("User \"anonymous\"");

        SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken(
                "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));
        assertThat(LogFormat.who()).isEqualTo("User \"anonymous\"");
    }

    @Test
    void formatsMegabytes() {
        assertThat(LogFormat.megabytes(5_242_880)).isEqualTo("5 MB");
        assertThat(LogFormat.megabytes(6_500_000)).isEqualTo("6.2 MB");
    }

    @Test
    void sizeVersusLimitFallsBackToBytesWhenRoundingHidesTheDifference() {
        assertThat(LogFormat.sizeVersusLimit(6_500_000, 5_242_880)).containsExactly("6.2 MB", "5 MB");
        assertThat(LogFormat.sizeVersusLimit(5_242_881, 5_242_880))
                .containsExactly("5,242,881 bytes", "5,242,880 bytes");
    }

    private static String action(String method, String path) {
        return LogFormat.action(new MockHttpServletRequest(method, path));
    }
}
