-- Notification outbox index for existing MySQL 8 databases.
-- New databases receive the same index from schema-mysql.sql.
DELIMITER $$

DROP PROCEDURE IF EXISTS campus_buddy_add_outbox_index_20261125$$

CREATE PROCEDURE campus_buddy_add_outbox_index_20261125()
SQL SECURITY INVOKER
BEGIN
    IF NOT EXISTS (
        SELECT 1
          FROM INFORMATION_SCHEMA.STATISTICS
         WHERE TABLE_SCHEMA = DATABASE()
           AND TABLE_NAME = 'notification'
           AND INDEX_NAME = 'idx_notif_status_publish'
    ) THEN
        ALTER TABLE notification
            ADD INDEX idx_notif_status_publish (status, publish_at);
    END IF;
END$$

DELIMITER ;

CALL campus_buddy_add_outbox_index_20261125();

DROP PROCEDURE campus_buddy_add_outbox_index_20261125;
