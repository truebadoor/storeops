package ru.storeops.core.fulfillment.application;

import java.util.NoSuchElementException;
import java.util.UUID;
import org.springframework.stereotype.Service;
import ru.storeops.core.fulfillment.domain.Attachment;
import ru.storeops.core.fulfillment.domain.port.AttachmentRepository;
import ru.storeops.core.ops.application.port.WorkOrderPort;
import ru.storeops.core.shared.application.port.CurrentUser;
import ru.storeops.core.shared.application.port.CurrentUserPort;
import ru.storeops.core.shared.application.port.StoragePort;
import ru.storeops.core.shared.domain.AccessDeniedException;
import ru.storeops.core.shared.domain.NotFoundException;
import ru.storeops.core.shared.domain.Role;

/**
 * Attachment download with the ACL contract: ADMIN/DISPATCHER/OPERATIONS_HEAD — любые;
 * TECHNICIAN — свои наряды; подрядчик — свой contractorId; STORE_DIRECTOR — свой storeId;
 * иначе 403.
 */
@Service
public class AttachmentService {

    private final AttachmentRepository attachments;
    private final WorkOrderPort workOrderPort;
    private final CurrentUserPort currentUserPort;
    private final StoragePort storage;

    public AttachmentService(AttachmentRepository attachments,
                             WorkOrderPort workOrderPort,
                             CurrentUserPort currentUserPort,
                             StoragePort storage) {
        this.attachments = attachments;
        this.workOrderPort = workOrderPort;
        this.currentUserPort = currentUserPort;
        this.storage = storage;
    }

    public record DownloadedAttachment(Attachment attachment, byte[] content) {
    }

    public DownloadedAttachment download(UUID attachmentId) {
        CurrentUser user = currentUserPort.require();
        Attachment attachment = attachments.findById(attachmentId)
                .orElseThrow(() -> NotFoundException.of("Вложение", attachmentId));

        if (attachment.workOrderId() == null) {
            // вложения вне наряда (резерв на будущее) — только служебные роли
            if (!user.hasAnyRole(Role.ADMIN, Role.DISPATCHER, Role.OPERATIONS_HEAD)) {
                throw new AccessDeniedException("Нет доступа к вложению");
            }
        } else {
            var snapshot = workOrderPort.snapshot(attachment.workOrderId());
            if (!WorkOrderAccess.canAccessAttachment(user, snapshot)) {
                throw new AccessDeniedException("Нет доступа к вложению");
            }
        }

        try {
            byte[] content = storage.open(attachment.storageKey()).readAllBytes();
            return new DownloadedAttachment(attachment, content);
        } catch (NoSuchElementException ex) {
            throw NotFoundException.of("Файл вложения", attachmentId);
        } catch (java.io.IOException ex) {
            throw new IllegalStateException("Ошибка чтения файла вложения: " + attachment.storageKey(), ex);
        }
    }
}
