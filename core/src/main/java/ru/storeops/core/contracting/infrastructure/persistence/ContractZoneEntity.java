package ru.storeops.core.contracting.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/** JPA-модель таблицы contract_zone (V1__init.sql): составной ключ (contract_id, service_zone_id). */
@Entity
@Table(name = "contract_zone")
@IdClass(ContractZoneEntity.Pk.class)
public class ContractZoneEntity {

    @Id
    @Column(name = "contract_id", nullable = false)
    private UUID contractId;

    @Id
    @Column(name = "service_zone_id", nullable = false)
    private UUID serviceZoneId;

    protected ContractZoneEntity() {
    }

    public ContractZoneEntity(UUID contractId, UUID serviceZoneId) {
        this.contractId = contractId;
        this.serviceZoneId = serviceZoneId;
    }

    public UUID contractId() {
        return contractId;
    }

    public UUID serviceZoneId() {
        return serviceZoneId;
    }

    /** Составной первичный ключ contract_zone. */
    public static class Pk implements Serializable {

        private UUID contractId;
        private UUID serviceZoneId;

        public Pk() {
        }

        public Pk(UUID contractId, UUID serviceZoneId) {
            this.contractId = contractId;
            this.serviceZoneId = serviceZoneId;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof Pk pk)) {
                return false;
            }
            return Objects.equals(contractId, pk.contractId) && Objects.equals(serviceZoneId, pk.serviceZoneId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(contractId, serviceZoneId);
        }
    }
}
