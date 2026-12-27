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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Service
public class NoteService {

    static final Set<String> SORTABLE_FIELDS = Set.of("createdAt", "updatedAt", "author", "lastModifiedBy");

    private final NoteRepository noteRepository;
    private final ObjectMapper objectMapper;
    private final long maxContentBytes;

    public NoteService(NoteRepository noteRepository,
                       ObjectMapper objectMapper,
                       @Value("${notes.max-content-bytes}") long maxContentBytes) {
        this.noteRepository = noteRepository;
        this.objectMapper = objectMapper;
        this.maxContentBytes = maxContentBytes;
    }

    /** Creates a note. The author (and first editor) is always the logged-in user. */
    @Transactional
    public NoteResponse create(String username, CreateNoteRequest request) {
        checkContentSize(username, null, request.content());
        Note note = noteRepository.saveAndFlush(new Note(username, request.content()));
        return NoteResponse.from(note);
    }

    @Transactional
    public NoteResponse update(String username, UUID id, UpdateNoteRequest request) {
        checkContentSize(username, id, request.content());

        Note note = noteRepository.findById(id).orElseThrow(() -> new NoteNotFoundException(id));
        if (!Objects.equals(note.getVersion(), request.version())) {
            throw new VersionConflictException(username, id, request.version(), note.getVersion());
        }

        note.updateContent(request.content(), username);
        // Flush now so the new version and updatedAt are in the response. If another user saved
        // between our read and this write, Hibernate's @Version check throws an
        // OptimisticLockingFailureException (mapped to 409 in GlobalExceptionHandler).
        return NoteResponse.from(noteRepository.saveAndFlush(note));
    }

    @Transactional(readOnly = true)
    public NoteResponse get(UUID id) {
        return noteRepository.findById(id)
                .map(NoteResponse::from)
                .orElseThrow(() -> new NoteNotFoundException(id));
    }

    @Transactional(readOnly = true)
    public NotePageResponse list(Pageable pageable) {
        checkSort(pageable.getSort());
        return NotePageResponse.from(noteRepository.findAll(pageable).map(NoteResponse::from));
    }

    @Transactional
    public void delete(UUID id) {
        if (!noteRepository.existsById(id)) {
            throw new NoteNotFoundException(id);
        }
        noteRepository.deleteById(id);
    }

    private void checkContentSize(String username, UUID noteId, JsonNode content) {
        long bytes = objectMapper.writeValueAsBytes(content).length;
        if (bytes > maxContentBytes) {
            throw new ContentTooLargeException(username, noteId, bytes, maxContentBytes);
        }
    }

    private static void checkSort(Sort sort) {
        for (Sort.Order order : sort) {
            if (!SORTABLE_FIELDS.contains(order.getProperty())) {
                throw new InvalidSortException(order.getProperty(), SORTABLE_FIELDS);
            }
        }
    }
}
