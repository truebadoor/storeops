-- ops (агент C): шаблон чек-листа ППР-плана копируется на наряд при генерации.
ALTER TABLE work_order ADD COLUMN checklist_template jsonb;
