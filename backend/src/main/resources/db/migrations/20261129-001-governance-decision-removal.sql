-- 日期：2026-11-29
-- 用途：对齐 PostgreSQL 与 MySQL/schema.sql 的取值集合，补充 REMOVAL。
-- MySQL 侧已含 REMOVAL，无需迁移。
ALTER TABLE governance_decision
    DROP CONSTRAINT IF EXISTS governance_decision_decision_type_check;

ALTER TABLE governance_decision
    ADD CONSTRAINT governance_decision_decision_type_check
    CHECK (decision_type IN ('BAN','UNBAN','DELIST','RELIST','COMPLAINT','ATTENDANCE','REVIEW','RECOVERY','REMOVAL'));
