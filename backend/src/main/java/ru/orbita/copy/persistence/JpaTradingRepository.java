package ru.orbita.copy.persistence;

import jakarta.persistence.*;
import java.util.*;
import org.springframework.stereotype.Repository;
import ru.orbita.control.InstrumentState;
import ru.orbita.copy.*;
import ru.orbita.journal.JournalEntry;
import ru.orbita.journal.persistence.JournalEntryEntity;

/** Uses the caller transaction and persistence context; does not open transactions. */
@Repository
public class JpaTradingRepository implements TradingRepository {
  private final EntityManager em;

  public JpaTradingRepository(EntityManager em) {
    this.em = em;
  }

  @Override
  public List<BrokerFill> fills(UUID id) {
    return em
        .createQuery("from BrokerFillEntity f where f.intentId=:id", BrokerFillEntity.class)
        .setParameter("id", id)
        .getResultList()
        .stream()
        .map(BrokerFillEntity::state)
        .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
  }

  @Override
  public List<CopyIntent> intents(Set<String> states) {
    return em
        .createQuery("from CopyIntent where status in :states", CopyIntentEntity.class)
        .setParameter("states", states)
        .getResultList()
        .stream()
        .map(CopyIntentEntity::state)
        .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
  }

  @Override
  public long waitingOppositeIntents(String instrument, String side) {
    return em.createQuery(
            "select count(i) from CopyIntent i where i.instrumentId=:instrument and i.side<>:side and i.status='WAITING'",
            Long.class)
        .setParameter("instrument", instrument)
        .setParameter("side", side)
        .getSingleResult();
  }

  @Override
  public long reservedLots(String instrument) {
    return em.createQuery(
            "select coalesce(sum(i.reservedLots),0) from CopyIntent i where i.instrumentId=:instrument",
            Long.class)
        .setParameter("instrument", instrument)
        .getSingleResult();
  }

  @Override
  public List<CopyIntent> instrumentIntents(String instrument, Set<String> states) {
    return em
        .createQuery(
            "from CopyIntent where instrumentId=:instrument and status in :states",
            CopyIntentEntity.class)
        .setParameter("instrument", instrument)
        .setParameter("states", states)
        .getResultList()
        .stream()
        .map(CopyIntentEntity::state)
        .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
  }

  @Override
  public long executionsRequiringRecovery(String instrument) {
    return em.createQuery(
            "select count(e) from SourceExecutionEntity e where e.instrumentId=:instrument and e.requiresRecovery=true",
            Long.class)
        .setParameter("instrument", instrument)
        .getSingleResult();
  }

  @Override
  public List<CopyIntent> moneyReservations(String currency) {
    return em
        .createQuery(
            "from CopyIntent i where upper(i.currency)=:currency and i.reservedMoney>0",
            CopyIntentEntity.class)
        .setParameter("currency", currency)
        .getResultList()
        .stream()
        .map(CopyIntentEntity::state)
        .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
  }

  @Override
  public List<CopyIntent> waitingHighWater() {
    return em
        .createQuery(
            "from CopyIntent i where i.status in ('WAITING','HALTED') order by i.prioritySequence desc,i.id desc",
            CopyIntentEntity.class)
        .setMaxResults(1)
        .getResultList()
        .stream()
        .map(CopyIntentEntity::state)
        .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
  }

  @Override
  public long countIntents(Set<String> states) {
    return em.createQuery("select count(i) from CopyIntent i where i.status in :states", Long.class)
        .setParameter("states", states)
        .getSingleResult();
  }

  @Override
  public List<CopyIntent> pendingCommissions() {
    return em
        .createQuery(
            "from CopyIntent where status in ('FINAL','HALTED','RETRIED') and actualCommission is null and (commissionReserve>0 or (acceptanceAttempt=true and acceptanceReconciled=false)) order by prioritySequence,id",
            CopyIntentEntity.class)
        .getResultList()
        .stream()
        .map(CopyIntentEntity::state)
        .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
  }

  @Override
  public List<UUID> reconciliationIds(Set<String> states) {
    return em.createQuery(
            "select i.id from CopyIntent i where i.status in :states or (i.acceptanceAttempt=true and i.status='FINAL' and i.acceptanceOrderReconciled=false and i.requestedLots>0) or (i.status='FINAL' and exists (select r.id from JournalEntry r where r.category='ORDER_EVIDENCE_RECHECK' and r.detail=str(i.id) and not exists (select c.id from JournalEntry c where c.category='ORDER_EVIDENCE_RECHECKED' and c.detail=r.detail and c.id>r.id))) order by i.createdAt,i.id",
            UUID.class)
        .setParameter("states", states)
        .getResultList();
  }

  @Override
  public List<CopyIntent> unsentIntents() {
    return em
        .createQuery(
            "from CopyIntent where status in ('WAITING','HALTED') order by prioritySequence,id",
            CopyIntentEntity.class)
        .getResultList()
        .stream()
        .map(CopyIntentEntity::state)
        .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
  }

  @Override
  public List<CopyIntent> waitingPage(QueuePosition after, QueuePosition highWater, int limit) {
    String query =
        "from CopyIntent i where i.status in ('WAITING','HALTED') "
            + "and (i.prioritySequence < :highPriority or "
            + "(i.prioritySequence = :highPriority and i.id <= :highId)) ";
    if (after != null)
      query +=
          "and (i.prioritySequence > :afterPriority or "
              + "(i.prioritySequence = :afterPriority and i.id > :afterId)) ";
    query += "order by i.prioritySequence,i.id";
    var selection =
        em.createQuery(query, CopyIntentEntity.class)
            .setParameter("highPriority", highWater.prioritySequence())
            .setParameter("highId", highWater.id());
    if (after != null) {
      selection
          .setParameter("afterPriority", after.prioritySequence())
          .setParameter("afterId", after.id());
    }
    return selection.setMaxResults(limit).getResultList().stream()
        .map(CopyIntentEntity::state)
        .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
  }

  @Override
  public CopyIntent lockIntent(UUID id) {
    return CopyIntentEntity.domain(
        em.find(CopyIntentEntity.class, id, LockModeType.PESSIMISTIC_WRITE));
  }

  @Override
  public CopyIntent intent(UUID id) {
    return CopyIntentEntity.domain(em.find(CopyIntentEntity.class, id));
  }

  @Override
  public InstrumentState instrument(String id) {
    var row = em.find(ru.orbita.control.persistence.InstrumentStateEntity.class, id);
    return row == null ? null : row.state();
  }

  @Override
  public BrokerFill fill(String id) {
    return BrokerFillEntity.domain(em.find(BrokerFillEntity.class, id));
  }

  @Override
  public MirrorPosition lockPosition(String id) {
    return MirrorPositionEntity.domain(
        em.find(MirrorPositionEntity.class, id, LockModeType.PESSIMISTIC_WRITE));
  }

  @Override
  public HoldingAllocation allocation(String id) {
    return HoldingAllocationEntity.domain(em.find(HoldingAllocationEntity.class, id));
  }

  @Override
  public void addBrokerFill(BrokerFill value) {
    em.persist(new BrokerFillEntity(value));
  }

  @Override
  public void addCopyIntent(CopyIntent value) {
    em.persist(new CopyIntentEntity(value));
  }

  @Override
  public void addHoldingAllocation(HoldingAllocation value) {
    em.persist(new HoldingAllocationEntity(value));
  }

  @Override
  public void appendJournal(JournalEntry value) {
    em.persist(new JournalEntryEntity(value));
  }

  @Override
  public void addMirrorPosition(MirrorPosition value) {
    em.persist(new MirrorPositionEntity(value));
  }
}
