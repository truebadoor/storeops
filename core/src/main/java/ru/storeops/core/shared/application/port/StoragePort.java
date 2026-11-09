package ru.storeops.core.shared.application.port;

import java.io.InputStream;

/**
 * Driven port for binary storage (photos before/after, act documents). Production adapter:
 * local docker volume; replacement with MinIO/S3 (system-design 8.6) is isolated here.
 */
public interface StoragePort {

    /** Stores content and returns the storage key that identifies it. */
    StoredFile store(String directory, String originalName, String contentType, InputStream content);

    /** Opens content by key; throws {@link java.util.NoSuchElementException} if absent. */
    InputStream open(String storageKey);

    void delete(String storageKey);
}
