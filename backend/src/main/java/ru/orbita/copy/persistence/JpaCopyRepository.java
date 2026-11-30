package ru.orbita.copy.persistence;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Repository;
import ru.orbita.copy.*;
import ru.orbita.journal.JournalEntry;
import ru.orbita.journal.persistence.JournalEntryEntity;

/** Uses the caller transaction and persistence context; does not open transactions. */
@Repository
public class JpaCopyRepository implements CopyRepository {
  private final EntityManager em;

  public JpaCopyRepository(EntityManager em) {
    this.em = em;
  }

  @Override
  public List<String> aliasTargets(String account, String canonicalTradeId) {
    return em.createQuery(
            "select distinct a.executionTradeId from SourceExecutionAliasEntity a where a.id.accountId=:account and a.canonicalTradeId=:canonicalTradeId",
            String.class)
        .setParameter("account", account)
        .setParameter("canonicalTradeId", canonicalTradeId)
        .setMaxResults(2)
        .getResultList();
  }

  @Override
  public List<JournalEntry> journal(long beforeId, int limit) {
    return em
        .createQuery(
            "from JournalEntry where id<:before order by id desc", JournalEntryEntity.class)
        .setParameter("before", beforeId)
        .setMaxResults(limit)
        .getResultList()
        .stream()
        .map(JournalEntryEntity::state)
        .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
  }

  @Override
  public List<HoldingAllocation> holdingAllocations() {
    return em
        .createQuery(
            "from HoldingAllocation order by sourceExecutionId", HoldingAllocationEntity.class)
        .getResultList()
        .stream()
        .map(HoldingAllocationEntity::state)
        .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
  }

  @Override
  public List<MirrorPosition> positions() {
    return em
        .createQuery("from MirrorPosition order by instrumentId", MirrorPositionEntity.class)
        .getResultList()
        .stream()
        .map(MirrorPositionEntity::state)
        .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
  }

  @Override
  public List<CopyIntent> recentIntents() {
    return em
        .createQuery("from CopyIntent order by createdAt desc,id", CopyIntentEntity.class)
        .setMaxResults(200)
        .getResultList()
        .stream()
        .map(CopyIntentEntity::state)
        .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
  }

  @Override
  public List<SourceExecutionState> acceptedExecutions(String order, String account, String id) {
    return em
        .createQuery(
            "from SourceExecutionEntity e where e.sourceOrderId=:order and e.accountId=:account and e.id<>:id and e.acceptedSequence>0",
            SourceExecutionEntity.class)
        .setParameter("order", order)
        .setParameter("account", account)
        .setParameter("id", id)
        .getResultList()
        .stream()
        .map(SourceExecutionEntity::state)
        .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
  }

  @Override
  public List<SourceExecutionState> pendingExecutions() {
    return em
        .createQuery(
            "from SourceExecutionEntity where disposition='RECEIVED' order by receivedSequence,id",
            SourceExecutionEntity.class)
        .setMaxResults(100)
        .getResultList()
        .stream()
        .map(SourceExecutionEntity::state)
        .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
  }

  @Override
  public Instant latestExecutionTime(String instrument) {
    return em.createQuery(
            "select max(e.executedAt) from SourceExecutionEntity e where e.instrumentId=:instrument",
            Instant.class)
        .setParameter("instrument", instrument)
        .getSingleResult();
  }

  @Override
  public SourceExecutionState execution(String id) {
    return SourceExecutionEntity.domain(em.find(SourceExecutionEntity.class, id));
  }

  @Override
  public IncomingReceipt receipt(String id) {
    return IncomingReceiptEntity.domain(em.find(IncomingReceiptEntity.class, id));
  }

  @Override
  public SourceExecutionAlias alias(SourceExecutionAliasId id) {
    return SourceExecutionAliasEntity.domain(
        em.find(SourceExecutionAliasEntity.class, new SourceExecutionAliasKey(id)));
  }

  @Override
  public void addCopyIntent(CopyIntent value) {
    em.persist(new CopyIntentEntity(value));
  }

  @Override
  public void addIncomingReceipt(IncomingReceipt value) {
    em.persist(new IncomingReceiptEntity(value));
  }

  @Override
  public void appendJournal(JournalEntry value) {
    em.persist(new JournalEntryEntity(value));
  }

  @Override
  public void addSourceExecutionAlias(SourceExecutionAlias value) {
    em.persist(new SourceExecutionAliasEntity(value));
  }

  @Override
  public void addSourceExecution(SourceExecutionState value) {
    em.persist(new SourceExecutionEntity(value));
  }

  @Override
  public void removeExecutionAndFlush(SourceExecutionState value) {
    em.remove(em.find(SourceExecutionEntity.class, value.getId()));
    em.flush();
  }

  @Override
  public void removeReceiptAndFlush(IncomingReceipt value) {
    em.remove(em.find(IncomingReceiptEntity.class, value.getId()));
    em.flush();
  }

  @Override
  public void removeReceipt(IncomingReceipt value) {
    em.remove(em.find(IncomingReceiptEntity.class, value.getId()));
  }
}
