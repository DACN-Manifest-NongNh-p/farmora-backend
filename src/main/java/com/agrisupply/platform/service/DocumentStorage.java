package com.agrisupply.platform.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import com.agrisupply.platform.domain.PlatformRule;
import com.agrisupply.platform.exception.ValidationFailedException;

/**
 * Keeps evidence files on the local disk, outside the database (DR-G05); the database keeps their storage key.
 * Accepts PDF, JPEG and PNG, recognised by their content rather than by their name, up to the size an admin sets.
 */
@Service
public class DocumentStorage {

    public record StoredFile(String key, String fileName, String contentType, long sizeBytes) {
    }

    /** A stored file ready to send back, under the name it was uploaded with. */
    public record Download(Resource resource, String fileName, String contentType) {
    }

    private static final Map<String, String> EXTENSIONS = Map.of(
            "application/pdf", "pdf", "image/jpeg", "jpg", "image/png", "png");

    private final Path root;
    private final PlatformRuleService rules;

    public DocumentStorage(@Value("${app.storage.dir:./data/uploads}") String dir, PlatformRuleService rules) {
        this.root = Path.of(dir).toAbsolutePath().normalize();
        this.rules = rules;
    }

    public StoredFile store(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw invalid("Choose a file to upload");
        }
        long maxBytes = rules.value(PlatformRule.MAX_EVIDENCE_FILE_SIZE_MB).longValue() * 1024 * 1024;
        if (file.getSize() > maxBytes) {
            throw invalid("The file is larger than " + maxBytes / (1024 * 1024) + " MB");
        }
        String contentType;
        try (InputStream in = file.getInputStream()) {
            contentType = detect(in.readNBytes(8));
        } catch (IOException failure) {
            throw invalid("The file could not be read");
        }
        if (contentType == null) {
            throw invalid("Only PDF, JPG and PNG files are accepted");
        }
        YearMonth month = YearMonth.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        String key = "%d/%02d/%s.%s".formatted(month.getYear(), month.getMonthValue(), UUID.randomUUID(), EXTENSIONS.get(contentType));
        Path target = root.resolve(key);
        try {
            Files.createDirectories(target.getParent());
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException failure) {
            throw new UncheckedIOException("Could not store the uploaded file", failure);
        }
        return new StoredFile(key, fileName(file.getOriginalFilename(), EXTENSIONS.get(contentType)), contentType, file.getSize());
    }

    public Resource load(String key) {
        Path path = root.resolve(key).normalize();
        if (!path.startsWith(root) || !Files.isRegularFile(path)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "The file is no longer available");
        }
        return new FileSystemResource(path);
    }

    /** Content type from the first bytes; null for anything that is not PDF, JPEG or PNG. */
    static String detect(byte[] head) {
        if (startsWith(head, 0x25, 0x50, 0x44, 0x46)) {
            return "application/pdf";
        }
        if (startsWith(head, 0xFF, 0xD8, 0xFF)) {
            return "image/jpeg";
        }
        if (startsWith(head, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)) {
            return "image/png";
        }
        return null;
    }

    private static boolean startsWith(byte[] head, int... signature) {
        if (head.length < signature.length) {
            return false;
        }
        for (int i = 0; i < signature.length; i++) {
            if ((head[i] & 0xFF) != signature[i]) {
                return false;
            }
        }
        return true;
    }

    /** The name the user gave, without folders, limited to 255 characters. */
    private static String fileName(String original, String extension) {
        String name = original == null ? "" : Arrays.stream(original.split("[/\\\\]")).reduce((a, b) -> b).orElse("").trim();
        if (name.isEmpty()) {
            name = "document." + extension;
        }
        return name.length() <= 255 ? name : name.substring(name.length() - 255);
    }

    private static ValidationFailedException invalid(String message) {
        return new ValidationFailedException(message, Map.of("file", message));
    }
}
