-- =====================================================================
-- contracting (W3-1, #116): архивация SLA-политик.
-- Таблица sla_policy (V1__init.sql) была единственным справочником без
-- status — в отличие от network / service_zone / store / sensor / contractor.
-- Статус нужен архивации POST /api/sla-policies/{id}/archive (идемпотентно,
-- 409 при активных ППР-планах). DELETE отсутствует — архивация односторонняя,
-- как у остальных справочников.
-- =====================================================================

ALTER TABLE sla_policy
    ADD COLUMN status varchar(16) NOT NULL DEFAULT 'ACTIVE'
        CHECK (status IN ('ACTIVE', 'ARCHIVED'));