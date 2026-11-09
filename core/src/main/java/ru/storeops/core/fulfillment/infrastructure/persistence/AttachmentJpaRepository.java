package ru.storeops.core.fulfillment.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface AttachmentJpaRepository extends JpaRepository<AttachmentEntity, UUID> {

    List<AttachmentEntity> findByVisitId(UUID visitId);
}
