package com.campusbuddy.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Service
public class OutboxPublisher {
    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);
    private static final String DUE = "status='PENDING' AND publish_at <= ? "
            + "AND (next_retry_at IS NULL OR next_retry_at <= ?)";
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final long appealMinutes;

    public OutboxPublisher(JdbcTemplate jdbc, PlatformTransactionManager manager,
                           @Value("${app.credit.appeal-minutes:10080}") long appealMinutes) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(manager);
        this.appealMinutes = appealMinutes;
    }

    public void publish() {
        LocalDateTime now = LocalDateTime.now();
        Timestamp cutoff = Timestamp.valueOf(now);
        try {
            int published;
            do {
                published = jdbc.update("UPDATE notification SET status='PUBLISHED', "
                                + "available_at=COALESCE(available_at,?), next_retry_at=NULL "
                                + "WHERE id IN (SELECT id FROM (SELECT id FROM notification WHERE " + DUE
                                + " AND decision_id IS NULL AND attendance_revision_id IS NULL "
                                + "ORDER BY publish_at,id LIMIT 500) AS batch)", cutoff, cutoff, cutoff);
            } while (published == 500);
        } catch (Exception failure) {
            publishIndividually(cutoff, false);
        }
        publishIndividually(cutoff, true);
        Timestamp oldest = jdbc.queryForObject("SELECT MIN(publish_at) FROM notification "
                + "WHERE status='PENDING' AND publish_at <= ?", Timestamp.class, cutoff);
        if (oldest != null && Duration.between(oldest.toLocalDateTime(), now).getSeconds() > 5) {
            log.warn("outbox backlog exceeds five seconds, oldestPendingSeconds={}",
                    Duration.between(oldest.toLocalDateTime(), now).getSeconds());
        }
    }

    private void publishIndividually(Timestamp cutoff, boolean linked) {
        List<Long> ids = jdbc.queryForList("SELECT id FROM notification WHERE " + DUE
                        + (linked ? " AND (decision_id IS NOT NULL OR attendance_revision_id IS NOT NULL)"
                        : " AND decision_id IS NULL AND attendance_revision_id IS NULL")
                        + " ORDER BY publish_at,id LIMIT 500", Long.class, cutoff, cutoff);
        for (Long id : ids) {
            try {
                tx.executeWithoutResult(status -> publishOne(id, cutoff));
            } catch (Exception failure) {
                try {
                    Integer attempts = jdbc.queryForObject("SELECT retry_count FROM notification WHERE id=?",
                            Integer.class, id);
                    long seconds = Math.min(300, 1L << Math.min(9, attempts == null ? 0 : attempts));
                    jdbc.update("UPDATE notification SET retry_count=retry_count+1,next_retry_at=? "
                                    + "WHERE id=? AND status='PENDING'",
                            Timestamp.valueOf(LocalDateTime.now().plusSeconds(seconds)), id);
                    log.warn("outbox publication failed, notificationId={}, retrySeconds={}", id, seconds);
                } catch (Exception unavailable) {
                    log.warn("outbox retry state unavailable, notificationId={}", id);
                }
            }
        }
    }

    private void publishOne(long id, Timestamp cutoff) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM notification WHERE id=? AND "
                + DUE + " FOR UPDATE", id, cutoff, cutoff);
        if (rows.isEmpty()) return;
        Map<String, Object> row = rows.get(0);
        LocalDateTime available = localTime(row.get("available_at"));
        if (available == null) available = LocalDateTime.now();
        Timestamp publishedAt = Timestamp.valueOf(available);
        Timestamp appealUntil = Timestamp.valueOf(available.plusMinutes(appealMinutes));
        jdbc.update("UPDATE notification SET status='PUBLISHED',available_at=?,next_retry_at=NULL WHERE id=?",
                publishedAt, id);
        Object revisionId = row.get("attendance_revision_id");
        if (revisionId != null) {
            jdbc.update("UPDATE attendance_revision SET available_at=?,appeal_until=? "
                            + "WHERE id=? AND available_at IS NULL", publishedAt, appealUntil, revisionId);
            jdbc.update("UPDATE governance_decision SET available_at=?,appeal_until=? "
                            + "WHERE attendance_revision_id=? AND available_at IS NULL",
                    publishedAt, appealUntil, revisionId);
        }
        if (row.get("decision_id") != null) {
            jdbc.update("UPDATE governance_decision SET available_at=?,appeal_until=? "
                            + "WHERE id=? AND available_at IS NULL", publishedAt,
                    Timestamp.valueOf(available.plusDays(7)), row.get("decision_id"));
        }
    }

    private static LocalDateTime localTime(Object value) {
        if (value instanceof LocalDateTime time) return time;
        if (value instanceof Timestamp time) return time.toLocalDateTime();
        return null;
    }
}
