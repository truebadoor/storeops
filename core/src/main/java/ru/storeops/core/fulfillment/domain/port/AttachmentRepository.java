package ru.storeops.core.fulfillment.domain.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ru.storeops.core.fulfillment.domain.Attachment;

/** Repository port for attachments (photos, documents). */
public interface AttachmentRepository {

    Attachment save(Attachment attachment);

    Optional<Attachment> findById(UUID id);

    List<Attachment> findByVisitId(UUID visitId);
}
