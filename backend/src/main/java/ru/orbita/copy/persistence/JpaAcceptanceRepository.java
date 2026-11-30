package ru.orbita.copy.persistence;

import jakarta.persistence.*;
import java.util.*;
import org.springframework.stereotype.Repository;
import ru.orbita.copy.*;
import ru.orbita.journal.JournalEntry;
import ru.orbita.journal.persistence.JournalEntryEntity;

/** Uses the caller persistence context; does not open transactions. */
@Repository
public class JpaAcceptanceRepository implements AcceptanceRepository {
  private final EntityManager em;

  public JpaAcceptanceRepository(EntityManager em) {
    this.em = em;
  }

  @Override
  public List<SourceExecutionState> acceptedPrefix(String account, String order, long sequence) {
    return em
        .createQuery(
            "from SourceExecutionEntity e where e.accountId=:account and e.sourceOrderId=:order and e.acceptedSequence<:sequence and e.acceptedSequence>0 order by e.acceptedSequence,e.id",
            SourceExecutionEntity.class)
        .setParameter("account", account)
        .setParameter("order", order)
        .setParameter("sequence", sequence)
        .getResultList()
        .stream()
        .map(SourceExecutionEntity::state)
        .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
  }

  @Override
  public List<ShadowCheck> recentChecks() {
    return em
        .createQuery("from ShadowCheck order by checkedAt desc,id", ShadowCheckEntity.class)
        .setMaxResults(100)
        .getResultList()
        .stream()
        .map(ShadowCheckEntity::state)
        .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
  }

  @Override
  public long liveAcceptanceRecords(String intentId) {
    return em.createQuery(
            "select count(j) from JournalEntry j where category='LIVE_ACCEPTED' and detail=:id",
            Long.class)
        .setParameter("id", intentId)
        .getSingleResult();
  }

  @Override
  public List<CopyIntent> liveCandidates() {
    return em
        .createQuery(
            "from CopyIntent where acceptanceAttempt=true and status='FINAL' and executedLots>0 and actualCommission is not null",
            CopyIntentEntity.class)
        .getResultList()
        .stream()
        .map(CopyIntentEntity::state)
        .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
  }

  @Override
  public String savedHistory(String executionId) {
    try (var rows =
        em.createQuery(
                "select c.independentHistory from ShadowCheck c where c.executionId=:id and c.executionMatches=true and c.independentHistory is not null order by c.checkedAt,c.id",
                String.class)
            .setParameter("id", executionId)
            .setMaxResults(1)
            .getResultStream()) {
      return rows.findFirst().orElse(null);
    }
  }

  @Override
  public long successfulChecks(String executionId, String version) {
    return em.createQuery(
            "select count(c) from ShadowCheck c where c.executionId=:id and c.algorithmVersion=:version and c.executionMatches=true and c.calculationMatches=true",
            Long.class)
        .setParameter("id", executionId)
        .setParameter("version", version)
        .getSingleResult();
  }

  @Override
  public SourceExecutionState firstAcceptedExecution(String side) {
    try (var rows =
        em.createQuery(
                "from SourceExecutionEntity where side=:side and coefficient is not null order by acceptedSequence,id",
                SourceExecutionEntity.class)
            .setParameter("side", side)
            .setMaxResults(1)
            .getResultStream()) {
      return rows.findFirst().map(SourceExecutionEntity::state).orElse(null);
    }
  }

  @Override
  public SourceExecutionState execution(String id) {
    return SourceExecutionEntity.domain(em.find(SourceExecutionEntity.class, id));
  }

  @Override
  public void addCheck(ShadowCheck value) {
    em.persist(new ShadowCheckEntity(value));
  }

  @Override
  public void appendJournal(JournalEntry value) {
    em.persist(new JournalEntryEntity(value));
  }
}
