package ru.storeops.core.fulfillment.infrastructure.web;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import ru.storeops.core.fulfillment.application.AttachmentService;

/**
 * Attachment download (tag: visits): binary content with Content-Type and
 * content-disposition; ACL inside {@link AttachmentService}.
 */
@RestController
public class AttachmentController {

    private final AttachmentService attachmentService;

    AttachmentController(AttachmentService attachmentService) {
        this.attachmentService = attachmentService;
    }

    @GetMapping("/api/attachments/{id}")
    public ResponseEntity<byte[]> download(@PathVariable UUID id) {
        var downloaded = attachmentService.download(id);
        var attachment = downloaded.attachment();

        HttpHeaders headers = new HttpHeaders();
        MediaType mediaType;
        try {
            mediaType = MediaType.parseMediaType(attachment.contentType());
        } catch (IllegalArgumentException ex) {
            mediaType = MediaType.APPLICATION_OCTET_STREAM;
        }
        headers.setContentType(mediaType);

        String fileName = attachment.originalName() == null || attachment.originalName().isBlank()
                ? "attachment"
                : attachment.originalName();
        ContentDisposition disposition = dispositionFor(mediaType, fileName);
        headers.set(HttpHeaders.CONTENT_DISPOSITION, disposition.toString());
        headers.setContentLength(downloaded.content().length);

        return new ResponseEntity<>(downloaded.content(), headers, HttpStatus.OK);
    }

    private static ContentDisposition dispositionFor(MediaType mediaType, String fileName) {
        // фото отдаём inline (просмотр в браузере), остальное — attachment
        ContentDisposition.Builder builder = "image".equals(mediaType.getType())
                ? ContentDisposition.inline()
                : ContentDisposition.attachment();
        return builder.filename(fileName, StandardCharsets.UTF_8).build();
    }
}
