package ru.storeops.core.shared.infrastructure.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LocalDiskStorageAdapterTest {

    @TempDir
    Path tempDir;

    @Test
    void storesAndReadsBackContent() throws Exception {
        var adapter = new LocalDiskStorageAdapter(tempDir.toString());
        byte[] content = "photo-bytes".getBytes(StandardCharsets.UTF_8);

        var stored = adapter.store("work-orders/2026/11", "photo.jpg", "image/jpeg",
                new ByteArrayInputStream(content));

        assertThat(stored.sizeBytes()).isEqualTo(content.length);
        assertThat(stored.contentType()).isEqualTo("image/jpeg");
        assertThat(stored.storageKey()).startsWith("work-orders/2026/11/");

        byte[] readBack = adapter.open(stored.storageKey()).readAllBytes();
        assertThat(readBack).isEqualTo(content);
    }

    @Test
    void sanitizesOriginalNameInKey() {
        var adapter = new LocalDiskStorageAdapter(tempDir.toString());

        var stored = adapter.store("dir", "../../etc/passwd", "application/octet-stream",
                new ByteArrayInputStream(new byte[0]));

        assertThat(stored.storageKey()).doesNotContain("..");
        assertThat(stored.storageKey()).startsWith("dir/");
    }

    @Test
    void rejectsPathTraversalInDirectory() {
        var adapter = new LocalDiskStorageAdapter(tempDir.toString());

        assertThatThrownBy(() -> adapter.store("../escape", "file.bin", "application/octet-stream",
                new ByteArrayInputStream(new byte[0])))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void deleteRemovesFile() throws Exception {
        var adapter = new LocalDiskStorageAdapter(tempDir.toString());
        var stored = adapter.store("dir", "a.bin", "application/octet-stream",
                new ByteArrayInputStream(new byte[] {1}));

        adapter.delete(stored.storageKey());

        assertThat(Files.exists(tempDir.resolve(stored.storageKey()))).isFalse();
        assertThatThrownBy(() -> adapter.open(stored.storageKey()))
                .isInstanceOf(java.util.NoSuchElementException.class);
    }

    @Test
    void keysAreUniqueAcrossCalls() {
        var adapter = new LocalDiskStorageAdapter(tempDir.toString());
        var first = adapter.store("dir", "a.bin", "application/octet-stream", new ByteArrayInputStream(new byte[0]));
        var second = adapter.store("dir", "a.bin", "application/octet-stream", new ByteArrayInputStream(new byte[0]));

        assertThat(first.storageKey()).isNotEqualTo(second.storageKey());
    }
}
