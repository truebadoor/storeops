package ru.storeops.core.fulfillment.application;

import java.util.Set;
import ru.storeops.core.ops.application.dto.WorkOrderSnapshot;
import ru.storeops.core.shared.application.port.CurrentUser;
import ru.storeops.core.shared.domain.Role;

/**
 * ABAC-scope decisions on work order related resources (ADR-5): internal roles see by
 * network/store scope, contractor users — only their own contractor's data.
 */
public final class WorkOrderAccess {

    /** Statuses that still allow editing execution data (part deletion until submit). */
    public static final Set<String> PRE_SUBMIT_STATUSES =
            Set.of("NEW", "ASSIGNED", "ACKNOWLEDGED", "EN_ROUTE", "IN_PROGRESS");

    private WorkOrderAccess() {
    }

    /** Reading work order related data (acceptance history etc.): network/store/contractor scopes. */
    public static boolean canRead(CurrentUser user, WorkOrderSnapshot workOrder) {
        if (user.hasAnyRole(Role.ADMIN, Role.DISPATCHER, Role.OPERATIONS_HEAD)) {
            return true;
        }
        if (user.hasRole(Role.NETWORK_MANAGER)
                && user.networkId() != null && user.networkId().equals(workOrder.networkId())) {
            return true;
        }
        if (user.hasRole(Role.TECHNICIAN)
                && user.userId().equals(workOrder.technicianId())) {
            return true;
        }
        if (user.contractorId() != null && user.contractorId().equals(workOrder.contractorId())) {
            return true;
        }
        if (user.hasRole(Role.STORE_DIRECTOR)
                && user.storeId() != null && user.storeId().equals(workOrder.storeId())) {
            return true;
        }
        return false;
    }

    /**
     * Attachment download ACL (контракт D): ADMIN/DISPATCHER/OPERATIONS_HEAD — любые;
     * подрядчик — наряды своего contractorId; TECHNICIAN — свои наряды (technicianId);
     * STORE_DIRECTOR — наряды своего storeId; иначе отказ (NETWORK_MANAGER не входит — 403).
     */
    public static boolean canAccessAttachment(CurrentUser user, WorkOrderSnapshot workOrder) {
        if (user.hasAnyRole(Role.ADMIN, Role.DISPATCHER, Role.OPERATIONS_HEAD)) {
            return true;
        }
        if (user.contractorId() != null && user.contractorId().equals(workOrder.contractorId())) {
            return true;
        }
        if (user.hasRole(Role.TECHNICIAN) && user.userId().equals(workOrder.technicianId())) {
            return true;
        }
        if (user.hasRole(Role.STORE_DIRECTOR)
                && user.storeId() != null && user.storeId().equals(workOrder.storeId())) {
            return true;
        }
        return false;
    }
}
