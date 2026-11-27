DELIMITER $$
DROP PROCEDURE IF EXISTS campus_add_outbox_reliability $$
CREATE PROCEDURE campus_add_outbox_reliability()
BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='notification' AND column_name='retry_count') THEN
        ALTER TABLE notification ADD COLUMN retry_count INT NOT NULL DEFAULT 0;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='notification' AND column_name='next_retry_at') THEN
        ALTER TABLE notification ADD COLUMN next_retry_at DATETIME NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='notification' AND column_name='available_at') THEN
        ALTER TABLE notification ADD COLUMN available_at DATETIME NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='notification' AND column_name='decision_id') THEN
        ALTER TABLE notification ADD COLUMN decision_id BIGINT NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='notification' AND column_name='attendance_revision_id') THEN
        ALTER TABLE notification ADD COLUMN attendance_revision_id BIGINT NULL;
    END IF;
END $$
DELIMITER ;
CALL campus_add_outbox_reliability();
DROP PROCEDURE campus_add_outbox_reliability;

UPDATE notification SET available_at=created_at WHERE status='PUBLISHED' AND available_at IS NULL;
UPDATE notification n JOIN attendance_revision r
  ON n.event_key=CONCAT('notify:attendance:',r.attendance_id,':v',r.version)
SET n.attendance_revision_id=r.id WHERE n.attendance_revision_id IS NULL;
UPDATE notification n JOIN governance_decision d ON (
  n.event_key IN (CONCAT('notify:ban:',d.id),CONCAT('notify:unban:',d.id))
  OR n.event_key LIKE CONCAT('notify:delist:',d.id,':%')
  OR (d.decision_type='REMOVAL' AND n.user_id=d.subject_user_id
      AND n.created_at=d.decided_at AND n.event_key LIKE CONCAT('notify:remove:',d.participation_id,':%')))
SET n.decision_id=d.id WHERE n.decision_id IS NULL;
UPDATE notification n JOIN complaint c ON n.event_key=CONCAT('notify:complaint:',c.id,':handled')
SET n.decision_id=c.decision_id WHERE n.decision_id IS NULL;
UPDATE notification n JOIN appeal a ON n.event_key=CONCAT('notify:appeal:',a.id,':reviewed')
SET n.decision_id=a.result_decision_id WHERE n.decision_id IS NULL;
UPDATE notification n JOIN recovery_request r ON n.event_key=CONCAT('notify:recovery:',r.id,':approved')
SET n.decision_id=r.result_decision_id WHERE n.decision_id IS NULL;

UPDATE attendance_revision r SET available_at=NULL,appeal_until=NULL
WHERE EXISTS (SELECT 1 FROM notification n WHERE n.attendance_revision_id=r.id AND n.status='PENDING')
  AND NOT EXISTS (SELECT 1 FROM notification n WHERE n.attendance_revision_id=r.id AND n.status='PUBLISHED');
UPDATE governance_decision d SET available_at=NULL,appeal_until=NULL
WHERE EXISTS (SELECT 1 FROM notification n WHERE n.decision_id=d.id AND n.status='PENDING')
  AND NOT EXISTS (SELECT 1 FROM notification n WHERE n.decision_id=d.id AND n.status='PUBLISHED');
