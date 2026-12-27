package note.taking.models.dto;

import org.springframework.data.domain.Page;

import java.util.List;

public record NotePageResponse(
        List<NoteResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
    public static NotePageResponse from(Page<NoteResponse> page) {
        return new NotePageResponse(
                page.getContent(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages());
    }
}
