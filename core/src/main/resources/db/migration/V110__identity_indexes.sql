-- =====================================================================
-- identity (агент B, диапазон V110–V119): индексы под запросы контекста.
-- Схема V1__init.sql не меняется. Seed-пользователи — диапазон V200+ (агент F).
-- =====================================================================

-- Поиск активных пользователей по роли (UserLookupPort.findActiveByRoleAndNetwork/Contractor)
CREATE INDEX idx_app_user_role_role ON app_user_role (role);

-- Фильтр /api/audit по действию (основной индекс audit_log покрывает только occurred_at и entity)
CREATE INDEX idx_audit_action ON audit_log (action);
