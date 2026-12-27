package note.taking.filters;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(OutputCaptureExtension.class)
class RequestSizeLimitFilterTest {

    private static final long LIMIT = 6 * 1024 * 1024; // 6 MB, as configured
    private final RequestSizeLimitFilter filter = new RequestSizeLimitFilter(LIMIT);

    @Test
    void bodyUnderLimitPassesThrough() throws Exception {
        MockHttpServletRequest request = post(new byte[1024]);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean reached = new AtomicBoolean();

        filter.doFilter(request, response, (req, res) -> {
            req.getInputStream().readAllBytes();
            reached.set(true);
        });

        assertThat(reached).isTrue();
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void declaredLengthOverLimitIsRejectedBeforeReadingAnything(CapturedOutput output) throws Exception {
        MockHttpServletRequest request = post(new byte[(int) LIMIT + 1]);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean reached = new AtomicBoolean();

        filter.doFilter(request, response, (req, res) -> reached.set(true));

        assertThat(reached).isFalse();
        assertThat(response.getStatus()).isEqualTo(413);
        assertThat(response.getContentType()).startsWith("application/problem+json");
        assertThat(response.getCharacterEncoding()).isEqualTo("UTF-8");
        assertThat(response.getContentAsString()).contains("\"status\":413");
        assertThat(output.getOut()).contains("WARN")
                .contains("Request to POST /api/notes was rejected: "
                        + "body is 6,291,457 bytes, bigger than the 6,291,456 bytes request limit");
    }

    @Test
    void clearlyOversizedBodyIsDescribedInMegabytes(CapturedOutput output) throws Exception {
        filter.doFilter(post(new byte[6_500_000]), new MockHttpServletResponse(), (req, res) -> { });

        assertThat(output.getOut())
                .contains("Request to POST /api/notes was rejected: body is 6.2 MB, bigger than the 6 MB request limit");
    }

    @Test
    void chunkedBodyWithoutLengthIsCutOffOnceItPassesTheLimit(CapturedOutput output) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/notes") {
            @Override
            public long getContentLengthLong() {
                return -1; // chunked: size not declared up front
            }

            @Override
            public int getContentLength() {
                return -1;
            }
        };
        request.setContent(new byte[(int) LIMIT + 100]);
        MockHttpServletResponse response = new MockHttpServletResponse();

        // Like Jackson, the downstream reader wraps the IOException in its own exception.
        FilterChain chain = (req, res) -> {
            try {
                req.getInputStream().readAllBytes();
            } catch (java.io.IOException e) {
                throw new IllegalStateException("Could not read JSON", e);
            }
        };
        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(413);
        assertThat(output.getOut()).contains(
                "Request to POST /api/notes was rejected: body grew past the 6 MB request limit while being read");
    }

    @Test
    void unrelatedErrorsAreNotTurnedInto413() {
        MockHttpServletRequest request = post(new byte[10]);
        MockHttpServletResponse response = new MockHttpServletResponse();

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> filter.doFilter(request, response, (req, res) -> {
            throw new IllegalStateException("something else broke");
        })).isInstanceOf(IllegalStateException.class);
    }

    private static MockHttpServletRequest post(byte[] body) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/notes");
        request.setContent(body);
        return request;
    }
}
