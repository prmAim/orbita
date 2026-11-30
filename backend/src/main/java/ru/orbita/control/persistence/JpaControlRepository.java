package ru.orbita.control.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Repository;
import ru.orbita.control.ControlRepository;
import ru.orbita.control.ControlState;
import ru.orbita.control.InstrumentState;
import ru.orbita.journal.JournalEntry;

@Repository
public class JpaControlRepository implements ControlRepository {
  private final EntityManager em;

  public JpaControlRepository(EntityManager em) {
    this.em = em;
  }

  @Override
  public ControlState find() {
    var row = em.find(ControlStateEntity.class, 1);
    return row == null ? null : row.state();
  }

  @Override
  public ControlState lock() {
    var row =
        em.find(
            ControlStateEntity.class,
            1,
            LockModeType.PESSIMISTIC_WRITE,
            Map.of("jakarta.persistence.lock.timeout", 5000));
    return row == null ? null : row.state();
  }

  @Override
  public List<InstrumentState> instruments() {
    return em
        .createQuery("from InstrumentState order by instrumentId", InstrumentStateEntity.class)
        .getResultList()
        .stream()
        .map(InstrumentStateEntity::state)
        .toList();
  }

  @Override
  public InstrumentState lockInstrument(String id) {
    InstrumentStateEntity state =
        em.find(InstrumentStateEntity.class, id, LockModeType.PESSIMISTIC_WRITE);
    if (state == null) {
      state = new InstrumentStateEntity(id);
      em.persist(state);
    }
    return state.state();
  }

  @Override
  public void appendJournal(Instant at, String category, String instrument, String detail) {
    em.persist(
        new ru.orbita.journal.persistence.JournalEntryEntity(
            new JournalEntry(at, category, instrument, detail)));
  }

  @Override
  public long latestJournalId() {
    // Native AUTO query previously flushed the whole persistence context here.
    if (em.isJoinedToTransaction()) em.flush();
    return em.createQuery("select coalesce(max(j.id), 0) from JournalEntry j", Long.class)
        .getSingleResult();
  }

  @Override
  public List<String> journalDetailsAfter(String category, long boundary) {
    return em.createQuery(
            "select j.detail from JournalEntry j where j.category=:category and j.id>:boundary",
            String.class)
        .setParameter("category", category)
        .setParameter("boundary", boundary)
        .getResultList();
  }

  @Override
  public long unreconciledAcceptanceAttempts() {
    return em.createQuery(
            "select count(i) from CopyIntent i where i.acceptanceAttempt=true and i.requestedLots>0 and i.acceptanceReconciled=false",
            Long.class)
        .getSingleResult();
  }
}
