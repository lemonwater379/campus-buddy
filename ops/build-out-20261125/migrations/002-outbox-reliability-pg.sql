ALTER TABLE notification ADD COLUMN IF NOT EXISTS retry_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE notification ADD COLUMN IF NOT EXISTS next_retry_at TIMESTAMP;
ALTER TABLE notification ADD COLUMN IF NOT EXISTS available_at TIMESTAMP;
ALTER TABLE notification ADD COLUMN IF NOT EXISTS decision_id BIGINT;
ALTER TABLE notification ADD COLUMN IF NOT EXISTS attendance_revision_id BIGINT;

UPDATE notification SET available_at=created_at WHERE status='PUBLISHED' AND available_at IS NULL;
UPDATE notification n SET attendance_revision_id=r.id
FROM attendance_revision r
WHERE n.attendance_revision_id IS NULL
  AND n.event_key='notify:attendance:' || r.attendance_id || ':v' || r.version;
UPDATE notification n SET decision_id=d.id FROM governance_decision d
WHERE n.decision_id IS NULL AND (
  n.event_key IN ('notify:ban:' || d.id,'notify:unban:' || d.id)
  OR n.event_key LIKE 'notify:delist:' || d.id || ':%'
  OR (d.decision_type='REMOVAL' AND n.user_id=d.subject_user_id
      AND n.created_at=d.decided_at AND n.event_key LIKE 'notify:remove:' || d.participation_id || ':%'));
UPDATE notification n SET decision_id=c.decision_id FROM complaint c
WHERE n.decision_id IS NULL AND n.event_key='notify:complaint:' || c.id || ':handled';
UPDATE notification n SET decision_id=a.result_decision_id FROM appeal a
WHERE n.decision_id IS NULL AND n.event_key='notify:appeal:' || a.id || ':reviewed';
UPDATE notification n SET decision_id=r.result_decision_id FROM recovery_request r
WHERE n.decision_id IS NULL AND n.event_key='notify:recovery:' || r.id || ':approved';

UPDATE attendance_revision r SET available_at=NULL,appeal_until=NULL
WHERE EXISTS (SELECT 1 FROM notification n WHERE n.attendance_revision_id=r.id AND n.status='PENDING')
  AND NOT EXISTS (SELECT 1 FROM notification n WHERE n.attendance_revision_id=r.id AND n.status='PUBLISHED');
UPDATE governance_decision d SET available_at=NULL,appeal_until=NULL
WHERE EXISTS (SELECT 1 FROM notification n WHERE n.decision_id=d.id AND n.status='PENDING')
  AND NOT EXISTS (SELECT 1 FROM notification n WHERE n.decision_id=d.id AND n.status='PUBLISHED');
