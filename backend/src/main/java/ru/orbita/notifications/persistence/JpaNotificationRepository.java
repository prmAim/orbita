package ru.orbita.notifications.persistence;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import ru.orbita.journal.JournalEntry;
import ru.orbita.journal.persistence.JournalEntryEntity;
import ru.orbita.notifications.NotificationRepository;

@Repository
public class JpaNotificationRepository implements NotificationRepository {
  private final EntityManager em;
  private final JdbcNotificationQueueDao queue;

  public JpaNotificationRepository(EntityManager em, JdbcNotificationQueueDao queue) {
    this.em = em;
    this.queue = queue;
  }

  private static final String EVENT =
      "select n.id,n.category,n.instrument,j.detail,n.status,n.automaticFailures,n.nextAttemptAt,n.telegramBlockUntil,n.lastResult,n.resolvedAt,n.resolutionText,n.resolutionCategory,n.retryAnnotatedNotificationOnCompletion from Notification n, JournalEntry j where j.id=n.journalId ";

  private static Event event(Object[] r) {
    return new Event(
        (UUID) r[0],
        (String) r[1],
        (String) r[2],
        (String) r[3],
        (String) r[4],
        (Integer) r[5],
        (Instant) r[6],
        (Instant) r[7],
        (String) r[8],
        (Instant) r[9],
        (String) r[10],
        (String) r[11],
        (Boolean) r[12]);
  }

  private <T> TypedQuery<T> query(String jpql, Class<T> type) {
    return em.createQuery(jpql, type).setFlushMode(FlushModeType.COMMIT);
  }

  private Query mutation(String jpql, Object... values) {
    var query = em.createQuery(jpql).setFlushMode(FlushModeType.COMMIT);
    for (int i = 0; i < values.length; i++) query.setParameter(i + 1, values[i]);
    return query;
  }

  private void insertAndFlush(Object entity) {
    em.persist(entity);
    // JDBC consumers and foreign keys must see the insert in the caller's transaction.
    em.flush();
    em.detach(entity);
  }

  @Override
  public long appendJournal(Instant occurredAt, String category, String instrument, String text) {
    var entity = new JournalEntryEntity(new JournalEntry(occurredAt, category, instrument, text));
    insertAndFlush(entity);
    return entity.getId();
  }

  @Override
  public void insert(
      UUID id, String category, String instrument, Instant occurredAt, long journal, Instant next) {
    var entity = new NotificationEntity();
    entity.id = id;
    entity.category = category;
    entity.instrument = instrument;
    entity.occurredAt = occurredAt;
    entity.journalId = journal;
    entity.status = "PENDING";
    entity.nextAttemptAt = next;
    entity.resolutionCategory = "RESOLVED";
    insertAndFlush(entity);
  }

  @Override
  public void insertAttempt(UUID attempt, UUID id, String kind, Instant now, String text) {
    var entity = new NotificationAttemptEntity();
    entity.id = attempt;
    entity.notificationId = id;
    entity.kind = kind;
    entity.startedAt = now;
    entity.payload = text;
    insertAndFlush(entity);
  }

  @Override
  public List<Event> find(UUID id) {
    return query(EVENT + "and n.id=:id", Object[].class)
        .setParameter("id", id)
        .getResultList()
        .stream()
        .map(JpaNotificationRepository::event)
        .toList();
  }

  @Override
  public List<Event> list(int limit) {
    return query(EVENT + "order by n.occurredAt desc,n.id desc", Object[].class)
        .setMaxResults(limit)
        .getResultList()
        .stream()
        .map(JpaNotificationRepository::event)
        .toList();
  }

  @Override
  public List<AttemptRecord> attempts(UUID id) {
    return query(
            "select a.id,a.kind,a.startedAt,a.completedAt,a.result,a.detail,a.payload from NotificationAttempt a where a.notificationId=:id order by a.startedAt,a.id",
            Object[].class)
        .setParameter("id", id)
        .getResultList()
        .stream()
        .map(
            r ->
                new AttemptRecord(
                    (UUID) r[0],
                    (String) r[1],
                    (Instant) r[2],
                    (Instant) r[3],
                    (String) r[4],
                    (String) r[5],
                    (String) r[6]))
        .toList();
  }

  @Override
  public String currentText(UUID id) {
    return query(
            "select j.detail from JournalEntry j where j.id=(select n.journalId from Notification n where n.id=:id)",
            String.class)
        .setParameter("id", id)
        .getSingleResult();
  }

  @Override
  public int updateText(UUID id, String text) {
    var ids =
        query("select n.journalId from Notification n where n.id=:id", Long.class)
            .setParameter("id", id)
            .getResultList();
    if (ids.isEmpty()) return 0;
    // Keep an already managed journal consistent; a bulk update could be overwritten at flush.
    var journal = em.find(JournalEntryEntity.class, ids.getFirst());
    if (journal == null) return 0;
    journal.setDetail(text);
    em.flush();
    return 1;
  }

  @Override
  public List<Event> lock(UUID id) {
    return lockEvent(id, null, false);
  }

  @Override
  public List<Event> lockSending(UUID id, UUID attempt) {
    return lockEvent(id, attempt, true);
  }

  private List<Event> lockEvent(UUID id, UUID attempt, boolean sending) {
    var selection =
        query(
                "select n from Notification n where n.id=:id"
                    + (!sending ? "" : " and n.claimId=:attempt and n.status='SENDING'"),
                NotificationEntity.class)
            .setParameter("id", id)
            .setLockMode(LockModeType.PESSIMISTIC_WRITE);
    if (sending) selection.setParameter("attempt", attempt);
    var rows = selection.getResultList();
    rows.forEach(em::detach);
    return rows.isEmpty() ? List.of() : find(id);
  }

  @Override
  public List<Stale> lockOverdueManual(UUID requested, Instant now, Instant cutoff) {
    var selection =
        query(
                "select n from Notification n where n.status='SENDING' and n.claimKind='MANUAL' and n.nextAttemptAt<=:now and n.claimStartedAt<=:cutoff"
                    + (requested == null ? "" : " and n.id=:id")
                    + " order by n.occurredAt,n.id",
                NotificationEntity.class)
            .setParameter("now", now)
            .setParameter("cutoff", cutoff)
            .setMaxResults(1)
            .setLockMode(LockModeType.PESSIMISTIC_WRITE);
    if (requested != null) selection.setParameter("id", requested);
    return selection.getResultList().stream()
        .map(
            n -> {
              var state =
                  new Stale(n.id, n.claimId, n.claimKind, n.automaticFailures, n.nextAttemptAt);
              em.detach(n);
              return state;
            })
        .toList();
  }

  @Override
  public List<Event> lockCandidate(UUID requested, boolean automatic, Instant now) {
    return queue.lockCandidate(requested, automatic, now);
  }

  @Override
  public List<Stale> lockInterrupted(UUID requested, Instant now, Instant cutoff) {
    return queue.lockInterrupted(requested, now, cutoff);
  }

  @Override
  public int annotate(UUID id, Instant at, String ownerText) {

    return mutation(
            "update Notification set resolvedAt=?1,resolutionText=?2,retryAnnotatedNotificationOnCompletion=true where id=?3",
            at,
            ownerText,
            id)
        .executeUpdate();
  }

  @Override
  public void markSending(UUID id, UUID attempt, Instant now, String kind) {

    mutation(
            "update Notification set status='SENDING',claimId=?1,claimStartedAt=?2,claimKind=?3,version=version+1 where id=?4",
            attempt,
            now,
            kind,
            id)
        .executeUpdate();
  }

  @Override
  public void completeAttempt(UUID attempt, Instant now, String outcome, String detail) {

    mutation(
            "update NotificationAttempt set completedAt=?1,result=?2,detail=?3 where id=?4",
            now,
            outcome,
            detail,
            attempt)
        .executeUpdate();
  }

  @Override
  public void complete(
      UUID id, String status, int failures, Instant next, Instant blocked, String detail) {

    mutation(
            "update Notification set status=?1,automaticFailures=?2,nextAttemptAt=?3,telegramBlockUntil=?4,claimId=null,claimStartedAt=null,claimKind=null,retryAnnotatedNotificationOnCompletion=false,lastResult=?5,version=version+1 where id=?6",
            status,
            failures,
            next,
            blocked,
            detail,
            id)
        .executeUpdate();
  }

  @Override
  public void interruptAttempt(UUID attempt, Instant now) {

    mutation(
            "update NotificationAttempt set completedAt=?1,result='NO_RESPONSE',detail='результат не дождался ответа' where id=?2 and completedAt is null",
            now,
            attempt)
        .executeUpdate();
  }

  @Override
  public void reschedule(UUID id, Instant next) {

    mutation(
            "update Notification set status='PENDING',nextAttemptAt=?1,claimId=null,claimStartedAt=null,claimKind=null,lastResult='результат не дождался ответа',version=version+1 where id=?2",
            next,
            id)
        .executeUpdate();
  }

  @Override
  public void resolve(UUID id, Instant at, String ownerText, String resolutionCategory) {

    mutation(
            "update Notification set resolvedAt=?1,resolutionText=?2,resolutionCategory=?3 where id=?4",
            at,
            ownerText,
            resolutionCategory,
            id)
        .executeUpdate();
  }

  @Override
  public void ignoreOpenAttempts(Instant now) {

    mutation(
            "update NotificationAttempt set completedAt=?1,result='RESTORED_COPY',detail='Очередь восстановленной копии не отправляется' where completedAt is null",
            now)
        .executeUpdate();
  }

  @Override
  public int ignorePending() {

    return mutation(
            "update Notification set status='IGNORED',claimId=null,claimStartedAt=null,claimKind=null,nextAttemptAt=null where status in ('PENDING','SENDING')")
        .executeUpdate();
  }
}
