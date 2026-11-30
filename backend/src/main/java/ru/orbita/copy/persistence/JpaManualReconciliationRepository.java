package ru.orbita.copy.persistence;

import jakarta.persistence.*;
import java.util.*;
import org.springframework.stereotype.Repository;
import ru.orbita.copy.*;
import ru.orbita.journal.JournalEntry;
import ru.orbita.journal.persistence.JournalEntryEntity;

/** Uses the caller persistence context; does not open transactions. */
@Repository
public class JpaManualReconciliationRepository implements ManualReconciliationRepository {
  private final EntityManager em;

  public JpaManualReconciliationRepository(EntityManager em) {
    this.em = em;
  }

  @Override
  public List<MirrorTradeReceipt> copiedHoldingReceipts(String instrument) {
    return em
        .createQuery(
            "from MirrorTradeReceipt where instrumentId=:instrument and copiedLotsApplied<>0",
            MirrorTradeReceiptEntity.class)
        .setParameter("instrument", instrument)
        .getResultList()
        .stream()
        .map(MirrorTradeReceiptEntity::state)
        .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
  }

  @Override
  public List<CopyIntent> executedIntents(String instrument) {
    return em
        .createQuery(
            "from CopyIntent where instrumentId=:instrument and executedLots>0",
            CopyIntentEntity.class)
        .setParameter("instrument", instrument)
        .getResultList()
        .stream()
        .map(CopyIntentEntity::state)
        .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
  }

  @Override
  public List<SourceExecutionState> orderedExecutions(String instrument) {
    return em
        .createQuery(
            "from SourceExecutionEntity where instrumentId=:instrument and executedAt is not null order by executedAt,id",
            SourceExecutionEntity.class)
        .setParameter("instrument", instrument)
        .getResultList()
        .stream()
        .map(SourceExecutionEntity::state)
        .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
  }

  @Override
  public long unresolvedIntents(String instrument) {
    return em.createQuery(
            "select count(i) from CopyIntent i where i.instrumentId=:instrument and i.status in ('SEND_STARTED','ACTIVE','UNKNOWN','CANCEL_STARTED')",
            Long.class)
        .setParameter("instrument", instrument)
        .getSingleResult();
  }

  @Override
  public long recordedFills(String tradeId) {
    return em.createQuery(
            "select count(f) from BrokerFillEntity f where f.tradeId=:trade", Long.class)
        .setParameter("trade", tradeId)
        .getSingleResult();
  }

  @Override
  public MirrorTradeReceipt receipt(String id) {
    return MirrorTradeReceiptEntity.domain(em.find(MirrorTradeReceiptEntity.class, id));
  }

  @Override
  public MirrorPosition lockPosition(String instrument) {
    return MirrorPositionEntity.domain(
        em.find(MirrorPositionEntity.class, instrument, LockModeType.PESSIMISTIC_WRITE));
  }

  @Override
  public void addPosition(MirrorPosition value) {
    em.persist(new MirrorPositionEntity(value));
  }

  @Override
  public void addReceipt(MirrorTradeReceipt value) {
    em.persist(new MirrorTradeReceiptEntity(value));
  }

  @Override
  public void appendJournal(JournalEntry value) {
    em.persist(new JournalEntryEntity(value));
  }
}
