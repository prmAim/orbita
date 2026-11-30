package ru.orbita.notifications.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import ru.orbita.notifications.NotificationRepository.Event;
import ru.orbita.notifications.NotificationRepository.Stale;

@Repository
public class JdbcNotificationQueueDao {
  private final JdbcTemplate db;

  public JdbcNotificationQueueDao(JdbcTemplate db) {
    this.db = db;
  }

  private static final String EVENT =
      "select n.*,j.detail as owner_text from notification n join journal_entry j on j.id=n.journal_id ";

  private static Instant instant(ResultSet rs, int column) throws SQLException {
    var value = rs.getTimestamp(column);
    return value == null ? null : value.toInstant();
  }

  private static Event view(ResultSet rs) throws SQLException {
    return new Event(
        rs.getObject("id", UUID.class),
        rs.getString("category"),
        rs.getString("instrument"),
        rs.getString("owner_text"),
        rs.getString("status"),
        rs.getInt("automatic_failures"),
        instant(rs, rs.findColumn("next_attempt_at")),
        instant(rs, rs.findColumn("telegram_block_until")),
        rs.getString("last_result"),
        instant(rs, rs.findColumn("resolved_at")),
        rs.getString("resolution_text"),
        rs.getString("resolution_category"),
        rs.getBoolean("retry_annotated_notification_on_completion"));
  }

  public List<Event> lockCandidate(UUID requested, boolean automatic, Instant now) {
    String scope;
    Object[] parameters;
    if (requested == null) {
      scope = "n.status='PENDING' and n.next_attempt_at<=?";
      parameters = new Object[] {Timestamp.from(now)};
    } else if (automatic) {
      scope = "n.id=? and n.status='PENDING' and n.next_attempt_at<=?";
      parameters = new Object[] {requested, Timestamp.from(now)};
    } else {
      scope = "n.id=?";
      parameters = new Object[] {requested};
    }

    return db.query(
        EVENT
            + "where "
            + scope
            + " order by n.occurred_at,n.id limit 1 for update of n skip locked",
        (rs, n) -> view(rs),
        parameters);
  }

  public List<Stale> lockInterrupted(UUID requested, Instant now, Instant cutoff) {
    String requestedScope = requested == null ? "" : " and id=?";
    Object[] staleParameters =
        requested == null
            ? new Object[] {Timestamp.from(cutoff), Timestamp.from(now)}
            : new Object[] {Timestamp.from(cutoff), Timestamp.from(now), requested};

    return db.query(
        "select id,claim_id,claim_kind,automatic_failures,next_attempt_at from notification where status='SENDING' and claim_started_at<=?"
            + " and (claim_kind is distinct from 'MANUAL' or next_attempt_at is null or next_attempt_at>?)"
            + requestedScope
            + " order by occurred_at,id for update skip locked",
        (rs, n) ->
            new Stale(
                rs.getObject(1, UUID.class),
                rs.getObject(2, UUID.class),
                rs.getString(3),
                rs.getInt(4),
                instant(rs, 5)),
        staleParameters);
  }
}
