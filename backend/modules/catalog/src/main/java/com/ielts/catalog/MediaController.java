package com.ielts.catalog;

import com.ielts.catalog.infrastructure.MediaStorageService;
import com.ielts.catalog.infrastructure.MediaStorageService.StoredMedia;
import java.io.IOException;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Uploading the audio and figures an exam refers to.
 *
 * <p>Editorial work, so it sits behind the same policy as content editing. The
 * files land in the directory the web tier serves {@code /media/} from, which is
 * mounted read-only there: nothing that can reach the static server can add to
 * it.
 */
@RestController
public class MediaController {

    public record ErrorResponse(String error) {
    }

    public record MediaLimits(boolean enabled, List<String> allowedExtensions, long maxUploadBytes) {
    }

    private final MediaStorageService media;

    public MediaController(MediaStorageService media) {
        this.media = media;
    }

    @PreAuthorize("hasAnyAuthority('Admin', 'Editor')")
    @PostMapping("/api/admin/media")
    public ResponseEntity<?> upload(@RequestParam("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            return ResponseEntity.badRequest().body(new ErrorResponse("Choose a file to upload."));
        }

        try {
            StoredMedia stored = media.store(file.getOriginalFilename(), file.getSize(), file.getInputStream());
            return "Stored".equals(stored.outcome())
                    ? ResponseEntity.ok(stored)
                    : ResponseEntity.badRequest().body(new ErrorResponse(stored.error()));
        } catch (IOException exception) {
            return ResponseEntity.badRequest().body(new ErrorResponse("The upload could not be read."));
        }
    }

    /** What the console needs to describe the file picker before anyone uses it. */
    @PreAuthorize("hasAnyAuthority('Admin', 'Editor')")
    @GetMapping("/api/admin/media/limits")
    public ResponseEntity<MediaLimits> limits() {
        return ResponseEntity.ok(new MediaLimits(
                media.isConfigured(), media.allowedExtensions(), media.maxUploadBytes()));
    }
}
