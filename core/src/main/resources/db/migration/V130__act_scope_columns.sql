-- =====================================================================
-- fulfillment (D): денормализация скоупа на таблице act.
-- Акты фильтруются по подрядчику/сети/магазину в списках (GET /api/acts);
-- JPA-связи между контекстами запрещены (ADR-1), поэтому скоуп-колонки
-- заполняются в момент создания акта из WorkOrderSnapshot.
-- =====================================================================

ALTER TABLE act ADD COLUMN network_id    uuid REFERENCES network (id);
ALTER TABLE act ADD COLUMN contractor_id uuid REFERENCES contractor (id);
ALTER TABLE act ADD COLUMN store_id      uuid REFERENCES store (id);

CREATE INDEX idx_act_network    ON act (network_id);
CREATE INDEX idx_act_contractor ON act (contractor_id);
CREATE INDEX idx_act_store      ON act (store_id);
