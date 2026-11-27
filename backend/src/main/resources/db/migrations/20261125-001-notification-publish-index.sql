-- Notification outbox index for existing PostgreSQL databases.
-- New databases receive the same index from schema.sql.
CREATE INDEX IF NOT EXISTS idx_notif_status_publish
    ON notification (status, publish_at);
