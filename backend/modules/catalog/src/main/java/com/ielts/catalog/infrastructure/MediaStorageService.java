package com.ielts.catalog.infrastructure;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Stores a Listening recording or a figure and hands back the URL an exam source
 * refers to it by.
 *
 * <p>Editors previously had to copy files onto the server themselves and type
 * the path into the source by hand, which meant an exam could be authored
 * entirely in the console and still not play.
 */
@Service
public class MediaStorageService {

    /** What may be uploaded, by extension. */
    private static final Map<String, String> ALLOWED = Map.of(
            "mp3", "audio/mpeg",
            "m4a", "audio/mp4",
            "ogg", "audio/ogg",
            "wav", "audio/wav",
            "png", "image/png",
            "jpg", "image/jpeg",
            "jpeg", "image/jpeg",
            "webp", "image/webp");

    /** The outcome, so the caller can say which of several things went wrong. */
    public record StoredMedia(String outcome, String url, String fileName, long bytes, String error) {

        static StoredMedia failed(String error) {
            return new StoredMedia("Rejected", null, null, 0, error);
        }
    }

    private final MediaStorageProperties properties;

    public MediaStorageService(MediaStorageProperties properties) {
        this.properties = properties;
    }

    public StoredMedia store(String originalName, long declaredSize, InputStream content) {
        if (!properties.isEnabled()) {
            return StoredMedia.failed("No media directory is configured on this deployment.");
        }
        if (declaredSize > properties.getMaxUploadBytes()) {
            return StoredMedia.failed(tooLarge());
        }

        String extension = extensionOf(originalName);
        if (!ALLOWED.containsKey(extension)) {
            return StoredMedia.failed("Only " + String.join(", ", allowedExtensions()) + " files can be uploaded.");
        }

        // A name derived from the upload, never the upload's own: a caller-supplied
        // name is the whole path-traversal problem, and two editors uploading
        // "part1.mp3" must not overwrite each other.
        String fileName = slug(originalName, extension)
                + "-" + UUID.randomUUID().toString().substring(0, 8) + "." + extension;

        try {
            Path root = Path.of(properties.getRoot()).toAbsolutePath().normalize();
            Files.createDirectories(root);
            Path target = root.resolve(fileName).normalize();
            // Belt and braces: the slug cannot contain a separator, but the check
            // costs nothing and being wrong would mean writing anywhere on disk.
            if (!target.startsWith(root)) {
                return StoredMedia.failed("That file name is not allowed.");
            }

            long written = Files.copy(content, target, StandardCopyOption.REPLACE_EXISTING);
            if (written > properties.getMaxUploadBytes()) {
                // The declared size can lie; this is what actually arrived.
                Files.deleteIfExists(target);
                return StoredMedia.failed(tooLarge());
            }

            return new StoredMedia("Stored", "/media/" + fileName, fileName, written, null);
        } catch (java.nio.file.AccessDeniedException exception) {
            // Overwhelmingly the cause: the mounted directory belongs to the
            // operator on the host and the container runs as its own user. Say
            // so, because the bare path tells them nothing they can act on.
            return StoredMedia.failed("The media directory is not writable by the server."
                    + " Make " + properties.getRoot() + " writable by the user the API runs as"
                    + " (in Docker that is uid 10001).");
        } catch (IOException exception) {
            return StoredMedia.failed("The file could not be written: " + exception.getMessage());
        }
    }

    public List<String> allowedExtensions() {
        return ALLOWED.keySet().stream().sorted().toList();
    }

    public boolean isConfigured() {
        return properties.isEnabled();
    }

    public long maxUploadBytes() {
        return properties.getMaxUploadBytes();
    }

    private String tooLarge() {
        return "That file is larger than the " + (properties.getMaxUploadBytes() / (1024 * 1024)) + " MB limit.";
    }

    private static String extensionOf(String name) {
        if (name == null) {
            return "";
        }
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /** Keeps something recognisable from the original name, and nothing else. */
    private static String slug(String name, String extension) {
        String base = name == null ? "" : name;
        int dot = base.lastIndexOf('.');
        if (dot >= 0) {
            base = base.substring(0, dot);
        }

        String cleaned = base.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-|-$)", "");
        if (cleaned.isBlank()) {
            cleaned = ALLOWED.getOrDefault(extension, "").startsWith("audio") ? "audio" : "image";
        }
        return cleaned.length() > 60 ? cleaned.substring(0, 60) : cleaned;
    }
}
