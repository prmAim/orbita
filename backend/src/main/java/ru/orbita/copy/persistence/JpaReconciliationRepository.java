package ru.orbita.copy.persistence;

import jakarta.persistence.EntityManager;
import java.util.*;
import org.springframework.stereotype.Repository;
import ru.orbita.copy.*;

/** Joins the service persistence context without opening a new transaction. */
@Repository
public class JpaReconciliationRepository implements ReconciliationRepository {
  private final EntityManager em;

  public JpaReconciliationRepository(EntityManager em) {
    this.em = em;
  }

  @Override
  public long activeIntents(String id) {
    return em.createQuery(
            "select count(i) from CopyIntent i where i.instrumentId=:id and i.status in ('SEND_STARTED','ACTIVE','UNKNOWN','CANCEL_STARTED')",
            Long.class)
        .setParameter("id", id)
        .getSingleResult();
  }

  @Override
  public List<MirrorPosition> positions() {
    return em
        .createQuery("from MirrorPosition", MirrorPositionEntity.class)
        .getResultList()
        .stream()
        .map(MirrorPositionEntity::state)
        .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
  }

  @Override
  public List<SourceExecutionState> sourceExecutions() {
    return em
        .createQuery("from SourceExecutionEntity", SourceExecutionEntity.class)
        .getResultList()
        .stream()
        .map(SourceExecutionEntity::state)
        .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
  }

  @Override
  public List<UUID> acceptanceCandidates() {
    return em.createQuery(
            "select i.id from CopyIntent i where i.acceptanceAttempt=true and i.acceptanceReconciled=false and i.status='FINAL' and i.acceptanceOrderReconciled=true and i.actualCommission is not null",
            UUID.class)
        .getResultList();
  }

  @Override
  public MirrorPosition position(String id) {
    return MirrorPositionEntity.domain(em.find(MirrorPositionEntity.class, id));
  }

  @Override
  public void addPosition(MirrorPosition value) {
    em.persist(new MirrorPositionEntity(value));
  }

  @Override
  public CopyIntent intent(UUID id) {
    return CopyIntentEntity.domain(em.find(CopyIntentEntity.class, id));
  }
}
