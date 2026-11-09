package ru.storeops.core.fulfillment.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.fulfillment.domain.Attachment;
import ru.storeops.core.fulfillment.domain.port.AttachmentRepository;

@Repository
@Transactional
class AttachmentRepositoryImpl implements AttachmentRepository {

    private final AttachmentJpaRepository jpa;

    AttachmentRepositoryImpl(AttachmentJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Attachment save(Attachment attachment) {
        return jpa.save(AttachmentEntity.fromDomain(attachment)).toDomain();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Attachment> findById(UUID id) {
        return jpa.findById(id).map(AttachmentEntity::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Attachment> findByVisitId(UUID visitId) {
        return jpa.findByVisitId(visitId).stream().map(AttachmentEntity::toDomain).toList();
    }
}
