package note.taking.services;

import note.taking.error.ContentTooLargeException;
import note.taking.error.InvalidSortException;
import note.taking.error.NoteNotFoundException;
import note.taking.error.VersionConflictException;
import note.taking.models.Note;
import note.taking.models.NoteRepository;
import note.taking.models.dto.CreateNoteRequest;
import note.taking.models.dto.NotePageResponse;
import note.taking.models.dto.NoteResponse;
import note.taking.models.dto.UpdateNoteRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.StringNode;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Business-logic unit tests for notes. No database, no Spring context. */
class NoteServiceTest {

    private static final long LIMIT = 5_242_880; // 5 MB
    private static final Instant CREATED = Instant.parse("2026-12-27T17:00:00Z");

    private final ObjectMapper json = JsonMapper.builder().build();
    private NoteRepository repository;
    private NoteService service;

    @BeforeEach
    void setUp() {
        repository = mock(NoteRepository.class);
        // Like the real repository, saving returns the same entity instance.
        when(repository.saveAndFlush(any(Note.class))).thenAnswer(call -> call.getArgument(0));
        service = new NoteService(repository, json, LIMIT);
    }

    // ---------- create ----------

    @Test
    void createSetsAuthorAndLastModifiedByToUserAndKeepsContent() {
        JsonNode content = json.readTree("{\"title\": \"Groceries\", \"items\": [\"milk\"]}");

        NoteResponse response = service.create("karen", new CreateNoteRequest(content));

        Note saved = captureSaved();
        assertThat(saved.getAuthor()).isEqualTo("karen");
        assertThat(saved.getLastModifiedBy()).isEqualTo("karen");
        assertThat(saved.getContent()).isEqualTo(content);
        assertThat(response.author()).isEqualTo("karen");
        assertThat(response.content()).isEqualTo(content);
    }

    @Test
    void createTakesAuthorOnlyFromUsernameArgument() {
        // Even if the content itself claims an author, the note's author is the logged-in user.
        JsonNode content = json.readTree("{\"author\": \"someone-else\"}");

        service.create("karen", new CreateNoteRequest(content));

        assertThat(captureSaved().getAuthor()).isEqualTo("karen");
    }

    @Test
    void createWithContentExactlyAtLimitSucceeds() {
        JsonNode content = stringOfSerializedSize(LIMIT);
        assertThat(json.writeValueAsBytes(content)).hasSize((int) LIMIT);

        service.create("karen", new CreateNoteRequest(content));

        verify(repository).saveAndFlush(any(Note.class));
    }

    @Test
    void createWithContentOneByteOverLimitThrowsAndSavesNothing() {
        JsonNode content = stringOfSerializedSize(LIMIT + 1);

        assertThatThrownBy(() -> service.create("karen", new CreateNoteRequest(content)))
                .isInstanceOfSatisfying(ContentTooLargeException.class, e -> {
                    assertThat(e.getUsername()).isEqualTo("karen");
                    assertThat(e.getNoteId()).isNull();
                    assertThat(e.getActualBytes()).isEqualTo(LIMIT + 1);
                    assertThat(e.getLimitBytes()).isEqualTo(LIMIT);
                });
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void contentSizeIsMeasuredInUtf8BytesNotCharacters() {
        // Each emoji is 2 Java chars but 4 UTF-8 bytes: under the limit in chars, over it in bytes.
        int emojis = (int) (LIMIT / 4);
        StringNode content = StringNode.valueOf("😀".repeat(emojis));
        assertThat(content.asString().length()).isLessThan((int) LIMIT);

        assertThatThrownBy(() -> service.create("karen", new CreateNoteRequest(content)))
                .isInstanceOf(ContentTooLargeException.class);
    }

    // ---------- update ----------

    @Test
    void updateReplacesContentAndBumpsLastModifiedBy() {
        Note existing = existingNote("karen", "{\"v\": 1}", 0L);
        JsonNode newContent = json.readTree("{\"v\": 2}");

        NoteResponse response = service.update("karen", existing.getId(), new UpdateNoteRequest(newContent, 0L));

        assertThat(response.content()).isEqualTo(newContent);
        assertThat(existing.getContent()).isEqualTo(newContent);
    }

    @Test
    void updateNeverChangesAuthorOrCreatedAt() {
        Note existing = existingNote("karen", "{\"v\": 1}", 0L);

        service.update("karen", existing.getId(), new UpdateNoteRequest(json.readTree("{\"v\": 2}"), 0L));

        assertThat(existing.getAuthor()).isEqualTo("karen");
        assertThat(existing.getCreatedAt()).isEqualTo(CREATED);
    }

    @Test
    void updateByAnotherUserSucceedsKeepsAuthorAndRecordsEditor() {
        Note existing = existingNote("karen", "{\"v\": 1}", 0L);

        NoteResponse response = service.update("alex", existing.getId(),
                new UpdateNoteRequest(json.readTree("{\"v\": 2}"), 0L));

        assertThat(response.author()).isEqualTo("karen");
        assertThat(response.lastModifiedBy()).isEqualTo("alex");
    }

    @Test
    void updateUnknownIdThrowsNotFound() {
        UUID id = UUID.randomUUID();
        when(repository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.update("karen", id, new UpdateNoteRequest(json.readTree("{}"), 0L)))
                .isInstanceOf(NoteNotFoundException.class);
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void updateWithStaleVersionThrowsConflictAndLeavesNoteUnchanged() {
        JsonNode original = json.readTree("{\"v\": 3}");
        Note existing = existingNote("karen", original.toString(), 3L);

        assertThatThrownBy(() -> service.update("alex", existing.getId(),
                new UpdateNoteRequest(json.readTree("{\"v\": 99}"), 2L)))
                .isInstanceOfSatisfying(VersionConflictException.class, e -> {
                    assertThat(e.getUsername()).isEqualTo("alex");
                    assertThat(e.getRequestedVersion()).isEqualTo(2L);
                    assertThat(e.getCurrentVersion()).isEqualTo(3L);
                });
        assertThat(existing.getContent()).isEqualTo(original);
        assertThat(existing.getLastModifiedBy()).isEqualTo("karen");
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void updateWithOversizedContentThrowsAndLeavesNoteUnchanged() {
        JsonNode original = json.readTree("{\"v\": 1}");
        Note existing = existingNote("karen", original.toString(), 0L);

        assertThatThrownBy(() -> service.update("alex", existing.getId(),
                new UpdateNoteRequest(stringOfSerializedSize(LIMIT + 1), 0L)))
                .isInstanceOfSatisfying(ContentTooLargeException.class,
                        e -> assertThat(e.getNoteId()).isEqualTo(existing.getId()));
        assertThat(existing.getContent()).isEqualTo(original);
        verify(repository, never()).saveAndFlush(any());
    }

    // ---------- get ----------

    @Test
    void getReturnsMappedNote() {
        Note existing = existingNote("karen", "{\"title\": \"Hi\"}", 4L);

        NoteResponse response = service.get(existing.getId());

        assertThat(response.id()).isEqualTo(existing.getId());
        assertThat(response.author()).isEqualTo("karen");
        assertThat(response.lastModifiedBy()).isEqualTo("karen");
        assertThat(response.createdAt()).isEqualTo(CREATED);
        assertThat(response.content().get("title").asString()).isEqualTo("Hi");
        assertThat(response.version()).isEqualTo(4L);
    }

    @Test
    void getUnknownIdThrowsNotFound() {
        UUID id = UUID.randomUUID();
        when(repository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(id))
                .isInstanceOfSatisfying(NoteNotFoundException.class, e -> assertThat(e.getNoteId()).isEqualTo(id));
    }

    // ---------- list ----------

    @Test
    void listPassesPageRequestThroughAndMapsEveryNote() {
        Note a = existingNote("karen", "{\"n\": 1}", 0L);
        Note b = existingNote("alex", "{\"n\": 2}", 0L);
        Pageable pageable = PageRequest.of(1, 2, Sort.by(Sort.Direction.DESC, "updatedAt"));
        when(repository.findAll(pageable)).thenReturn(new PageImpl<>(List.of(a, b), pageable, 5));

        NotePageResponse page = service.list(pageable);

        verify(repository).findAll(pageable);
        assertThat(page.content()).extracting(NoteResponse::author).containsExactly("karen", "alex");
        assertThat(page.page()).isEqualTo(1);
        assertThat(page.size()).isEqualTo(2);
        assertThat(page.totalElements()).isEqualTo(5);
        assertThat(page.totalPages()).isEqualTo(3);
    }

    @Test
    void listRejectsSortingByUnknownField() {
        Pageable pageable = PageRequest.of(0, 20, Sort.by("passwordHash"));

        assertThatThrownBy(() -> service.list(pageable)).isInstanceOf(InvalidSortException.class);
        verify(repository, never()).findAll(any(Pageable.class));
    }

    // ---------- delete ----------

    @Test
    void deleteRemovesExistingNote() {
        UUID id = UUID.randomUUID();
        when(repository.existsById(id)).thenReturn(true);

        service.delete(id);

        verify(repository).deleteById(id);
    }

    @Test
    void deleteUnknownIdThrowsNotFoundAndDeletesNothing() {
        UUID id = UUID.randomUUID();
        when(repository.existsById(id)).thenReturn(false);

        assertThatThrownBy(() -> service.delete(id)).isInstanceOf(NoteNotFoundException.class);
        verify(repository, never()).deleteById(any());
    }

    // ---------- helpers ----------

    private Note captureSaved() {
        ArgumentCaptor<Note> captor = ArgumentCaptor.forClass(Note.class);
        verify(repository).saveAndFlush(captor.capture());
        return captor.getValue();
    }

    /** A note as if loaded from the database (with id, version and timestamps set). */
    private Note existingNote(String author, String contentJson, long version) {
        Note note = new Note(author, json.readTree(contentJson));
        UUID id = UUID.randomUUID();
        ReflectionTestUtils.setField(note, "id", id);
        ReflectionTestUtils.setField(note, "version", version);
        ReflectionTestUtils.setField(note, "createdAt", CREATED);
        ReflectionTestUtils.setField(note, "updatedAt", CREATED);
        when(repository.findById(id)).thenReturn(Optional.of(note));
        return note;
    }

    /** A JSON string value whose serialized form ("...") is exactly {@code bytes} long. */
    private static StringNode stringOfSerializedSize(long bytes) {
        return StringNode.valueOf("x".repeat((int) bytes - 2)); // minus the two quote characters
    }
}
