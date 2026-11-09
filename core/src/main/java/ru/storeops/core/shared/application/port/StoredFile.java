package ru.storeops.core.shared.application.port;

/** Result of a successful {@link StoragePort#store} call. */
public record StoredFile(String storageKey, long sizeBytes, String contentType) {
}
