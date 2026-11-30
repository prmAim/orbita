package ru.orbita.broker.persistence;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import ru.orbita.broker.BrokerConnectivityRepository;
import ru.orbita.journal.JournalEntry;
import ru.orbita.journal.persistence.JournalEntryEntity;

@Repository
public class JpaBrokerConnectivityRepository implements BrokerConnectivityRepository {
  private final EntityManager em;
  private final JdbcTemplate db;

  public JpaBrokerConnectivityRepository(EntityManager em, JdbcTemplate db) {
    this.em = em;
    this.db = db;
  }

  @Override
  public void markLost(UUID id, Instant at) {
    update("lossNotificationId=:id,lostAt=:at")
        .setParameter("id", id)
        .setParameter("at", at)
        .executeUpdate();
  }

  @Override
  public String controlMode() {
    // Match the former JDBC read: do not flush unrelated pending control changes.
    return em.createQuery("select c.mode from ControlState c where c.id=1", String.class)
        .setFlushMode(FlushModeType.COMMIT)
        .getSingleResult();
  }

  @Override
  public void markRecovered(Instant at) {
    update("lossNotificationId=null,lostAt=null,lastRecoveredAt=:at")
        .setParameter("at", at)
        .executeUpdate();
  }

  @Override
  public void ensureState() {
    // A concurrent initializer must not abort the caller's transaction on a unique conflict.
    db.update("insert into broker_connectivity(singleton) values(true) on conflict do nothing");
  }

  @Override
  public void appendRestoreJournal(Instant at, String text) {
    em.persist(
        new JournalEntryEntity(
            new JournalEntry(at, "BROKER_CONNECTIVITY_RESTORE_RESET", null, text)));
    em.flush();
  }

  @Override
  public void resetRestored(UUID session) {
    update("lossNotificationId=null,lostAt=null,lastRecoveredAt=null,restoreSession=:session")
        .setParameter("session", session)
        .executeUpdate();
  }

  @Override
  public State lock() {
    var entity =
        em.createQuery(
                "select b from BrokerConnectivity b where b.singleton=true",
                BrokerConnectivityEntity.class)
            .setFlushMode(FlushModeType.COMMIT)
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .getSingleResult();
    // This adapter never keeps a managed singleton across bulk writes; the row lock remains held.
    var state = entity.state();
    em.detach(entity);
    return state;
  }

  private Query update(String assignments) {
    return em.createQuery("update BrokerConnectivity set " + assignments + " where singleton=true")
        .setFlushMode(FlushModeType.COMMIT);
  }
}
