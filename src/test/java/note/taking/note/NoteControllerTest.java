package note.taking.note;

import note.taking.auth.SecurityConfig;
import note.taking.error.NoteNotFoundException;
import note.taking.models.dto.CreateNoteRequest;
import note.taking.models.dto.NotePageResponse;
import note.taking.models.dto.NoteResponse;
import note.taking.services.NoteService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = NoteController.class,
        properties = "notes.jwt.secret=test-only-secret-that-is-at-least-32-bytes-long")
@Import(SecurityConfig.class)
class NoteControllerTest {

    private static final UUID ID = UUID.fromString("3f6c1e2a-8b7d-4c1a-9f0e-2d5b6a7c8e9f");

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @MockitoBean NoteService noteService;

    @Test
    void createReturns201WithLocationAndBody() throws Exception {
        when(noteService.create(eq("karen"), any())).thenReturn(sampleNote());

        mvc.perform(post("/api/notes").with(jwt().jwt(j -> j.subject("karen")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\": {\"title\": \"Groceries\"}}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/notes/" + ID))
                .andExpect(jsonPath("$.id").value(ID.toString()))
                .andExpect(jsonPath("$.author").value("karen"))
                .andExpect(jsonPath("$.lastModifiedBy").value("karen"))
                .andExpect(jsonPath("$.createdAt").value("2026-12-27T17:30:00Z"))
                .andExpect(jsonPath("$.updatedAt").value("2026-12-27T17:30:00Z"))
                .andExpect(jsonPath("$.content.title").value("Groceries"))
                .andExpect(jsonPath("$.version").value(0));
    }

    @Test
    void createIgnoresAuthorInBodyAndUsesTokenUsername() throws Exception {
        when(noteService.create(any(), any())).thenReturn(sampleNote());

        mvc.perform(post("/api/notes").with(jwt().jwt(j -> j.subject("karen")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"author\": \"mallory\", \"content\": {\"title\": \"Groceries\"}}"))
                .andExpect(status().isCreated());

        verify(noteService).create(eq("karen"), any(CreateNoteRequest.class));
    }

    @Test
    void createWithoutContentIs400() throws Exception {
        mvc.perform(post("/api/notes").with(jwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(noteService);
    }

    @Test
    void createWithMalformedJsonIs400() throws Exception {
        mvc.perform(post("/api/notes").with(jwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not json"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updatePassesEditorIdAndBody() throws Exception {
        when(noteService.update(eq("alex"), eq(ID), any())).thenReturn(sampleNote());

        mvc.perform(put("/api/notes/" + ID).with(jwt().jwt(j -> j.subject("alex")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\": {\"title\": \"Groceries\"}, \"version\": 0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(ID.toString()));
    }

    @Test
    void updateWithoutVersionIs400() throws Exception {
        mvc.perform(put("/api/notes/" + ID).with(jwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\": {}}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(noteService);
    }

    @Test
    void getReturnsNote() throws Exception {
        when(noteService.get(ID)).thenReturn(sampleNote());

        mvc.perform(get("/api/notes/" + ID).with(jwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.title").value("Groceries"));
    }

    @Test
    void getUnknownNoteIs404() throws Exception {
        when(noteService.get(ID)).thenThrow(new NoteNotFoundException(ID));

        mvc.perform(get("/api/notes/" + ID).with(jwt())).andExpect(status().isNotFound());
    }

    @Test
    void getWithMalformedIdIs400() throws Exception {
        mvc.perform(get("/api/notes/abc123").with(jwt())).andExpect(status().isBadRequest());
        verifyNoInteractions(noteService);
    }

    @Test
    void listDefaultsToPage0Size20NewestFirst() throws Exception {
        when(noteService.list(any())).thenReturn(new NotePageResponse(List.of(sampleNote()), 0, 20, 1, 1));

        mvc.perform(get("/api/notes").with(jwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(ID.toString()))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1));

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(noteService).list(pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isZero();
        assertThat(pageable.getValue().getPageSize()).isEqualTo(20);
        assertThat(pageable.getValue().getSort()).isEqualTo(Sort.by(Sort.Direction.DESC, "updatedAt"));
    }

    @Test
    void listPassesRequestedPaging() throws Exception {
        when(noteService.list(any())).thenReturn(new NotePageResponse(List.of(), 2, 5, 0, 0));

        mvc.perform(get("/api/notes?page=2&size=5&sort=createdAt,asc").with(jwt()))
                .andExpect(status().isOk());

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(noteService).list(pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isEqualTo(2);
        assertThat(pageable.getValue().getPageSize()).isEqualTo(5);
        assertThat(pageable.getValue().getSort()).isEqualTo(Sort.by(Sort.Direction.ASC, "createdAt"));
    }

    @Test
    void deleteReturns204() throws Exception {
        mvc.perform(delete("/api/notes/" + ID).with(jwt()))
                .andExpect(status().isNoContent());
        verify(noteService).delete(ID);
    }

    @Test
    void deleteUnknownNoteIs404() throws Exception {
        doThrow(new NoteNotFoundException(ID)).when(noteService).delete(ID);

        mvc.perform(delete("/api/notes/" + ID).with(jwt())).andExpect(status().isNotFound());
    }

    @Test
    void everyEndpointRequiresLogin() throws Exception {
        mvc.perform(get("/api/notes")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/notes/" + ID)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/notes").contentType(MediaType.APPLICATION_JSON).content("{\"content\": {}}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(put("/api/notes/" + ID).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\": {}, \"version\": 0}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/notes/" + ID)).andExpect(status().isUnauthorized());
        verifyNoInteractions(noteService);
    }

    private NoteResponse sampleNote() {
        Instant time = Instant.parse("2026-12-27T17:30:00Z");
        return new NoteResponse(ID, "karen", "karen", time, time,
                json.readTree("{\"title\": \"Groceries\"}"), 0L);
    }
}
