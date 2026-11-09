package ru.storeops.core.shared.infrastructure.storage;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import ru.storeops.core.shared.application.port.StoredFile;
import ru.storeops.core.shared.application.port.StoragePort;

/**
 * Local-volume implementation of {@link StoragePort} (pilot single-VM layout,
 * system-design 8.6). Replacement with MinIO/S3 later changes only this adapter.
 */
@Component
public class LocalDiskStorageAdapter implements StoragePort {

    private final Path root;

    public LocalDiskStorageAdapter(@Value("${storeops.storage.local-dir:./data/photos}") String rootDir) {
        this.root = Path.of(rootDir).toAbsolutePath().normalize();
        try {
            Files.createDirectories(root);
        } catch (IOException ex) {
            throw new IllegalStateException("Не удалось создать каталог хранилища: " + root, ex);
        }
    }

    @Override
    public StoredFile store(String directory, String originalName, String contentType, InputStream content) {
        var safeDir = sanitize(directory);
        var safeName = sanitizeFileName(originalName);
        var storageKey = safeDir + "/" + UUID.randomUUID() + "-" + safeName;
        Path target = root.resolve(storageKey).normalize();
        if (!target.startsWith(root)) {
            throw new IllegalArgumentException("Ключ хранилища выходит за пределы корня");
        }
        try {
            Files.createDirectories(target.getParent());
            long size;
            try (content) {
                size = Files.copy(content, target);
            }
            return new StoredFile(storageKey, size, contentType);
        } catch (IOException ex) {
            throw new IllegalStateException("Ошибка записи файла в хранилище: " + storageKey, ex);
        }
    }

    @Override
    public InputStream open(String storageKey) {
        Path target = root.resolve(storageKey).normalize();
        if (!target.startsWith(root)) {
            throw new NoSuchElementException("Файл не найден: " + storageKey);
        }
        try {
            return Files.newInputStream(target);
        } catch (IOException ex) {
            throw new NoSuchElementException("Файл не найден: " + storageKey);
        }
    }

    @Override
    public void delete(String storageKey) {
        Path target = root.resolve(storageKey).normalize();
        if (!target.startsWith(root)) {
            throw new IllegalArgumentException("Ключ хранилища выходит за пределы корня");
        }
        try {
            Files.deleteIfExists(target);
        } catch (IOException ex) {
            throw new IllegalStateException("Ошибка удаления файла: " + storageKey, ex);
        }
    }

    private static String sanitize(String segment) {
        if (segment == null || segment.isBlank() || segment.contains("..") || segment.startsWith("/")) {
            throw new IllegalArgumentException("Недопустимый каталог хранилища: " + segment);
        }
        return segment.replace('\\', '/').replaceAll("[^a-zA-Z0-9/_-]", "-");
    }

    private static String sanitizeFileName(String name) {
        String safe = name == null || name.isBlank() ? "file" : name;
        return safe.replace('\\', '/').substring(safe.replace('\\', '/').lastIndexOf('/') + 1)
                .replaceAll("[^a-zA-Z0-9._-]", "_");
    }
}
