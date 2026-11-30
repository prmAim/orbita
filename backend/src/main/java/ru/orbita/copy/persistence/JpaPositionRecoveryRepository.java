package ru.orbita.copy.persistence;

import jakarta.persistence.EntityManager;
import java.util.*;
import org.springframework.stereotype.Repository;
import ru.orbita.copy.*;
import ru.orbita.journal.JournalEntry;
import ru.orbita.journal.persistence.JournalEntryEntity;

/** Joins the service persistence context without opening a new transaction. */
@Repository
public class JpaPositionRecoveryRepository implements PositionRecoveryRepository {
  private final EntityManager em;

  public JpaPositionRecoveryRepository(EntityManager em) {
    this.em = em;
  }

  @Override
  public long appliedManualLots(String cycle) {
    return em.createQuery(
            "select coalesce(sum(r.copiedLotsApplied),0) from MirrorTradeReceipt r where r.sourceCycleId=:cycle",
            Long.class)
        .setParameter("cycle", cycle)
        .getSingleResult();
  }

  @Override
  public List<CopyIntent> cycleIntents(List<String> ids) {
    return em
        .createQuery(
            "from CopyIntent where executionId in :ids order by createdAt,id",
            CopyIntentEntity.class)
        .setParameter("ids", ids)
        .getResultList()
        .stream()
        .map(CopyIntentEntity::state)
        .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
  }

  @Override
  public long unattributedManualReductions(String instrument) {
    return em.createQuery(
            "select count(r) from MirrorTradeReceipt r where r.instrumentId=:instrument and r.copiedLotsApplied<>0 and r.sourceCycleId is null",
            Long.class)
        .setParameter("instrument", instrument)
        .getSingleResult();
  }

  @Override
  public List<SourceExecutionState> orderedExecutions() {
    return em
        .createQuery(
            "from SourceExecutionEntity where executedAt is not null order by instrumentId,executedAt,id",
            SourceExecutionEntity.class)
        .getResultList()
        .stream()
        .map(SourceExecutionEntity::state)
        .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
  }

  @Override
  public MirrorPosition position(String id) {
    return MirrorPositionEntity.domain(em.find(MirrorPositionEntity.class, id));
  }

  @Override
  public void addIntent(CopyIntent value) {
    em.persist(new CopyIntentEntity(value));
  }

  @Override
  public void appendJournal(JournalEntry value) {
    em.persist(new JournalEntryEntity(value));
  }
}
