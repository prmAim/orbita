package ru.orbita.control.persistence;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import ru.orbita.control.CapitalCandidateRepository;

@Repository
public class JpaCapitalCandidateRepository implements CapitalCandidateRepository {
  private final EntityManager em;

  public JpaCapitalCandidateRepository(EntityManager em) {
    this.em = em;
  }

  @Override
  public void insert(Candidate candidate) {
    var entity = new CapitalCandidateEntity(candidate);
    em.persist(entity);
    // Execute the insert before the service samples the pre-COMMIT bound (ADR-0002).
    em.flush();
    em.detach(entity);
  }

  @Override
  public Optional<Values> accepted(UUID id) {
    return em
        .createQuery(
            "select c.coefficient,c.ratioNumerator,c.ratioDenominator from CapitalCandidate c where c.id=:id and c.status='QUALIFIED'",
            Object[].class)
        .setParameter("id", id)
        .setFlushMode(FlushModeType.COMMIT)
        .getResultList()
        .stream()
        .map(
            row ->
                new Values(
                    (BigDecimal) row[0],
                    ((BigDecimal) row[1]).toBigIntegerExact(),
                    ((BigDecimal) row[2]).toBigIntegerExact()))
        .findFirst();
  }

  private static final String CONFIRMATION =
      "c.commitAckElapsedNanos=:elapsed,c.persistenceEarliest=:earliest,c.persistenceLatest=:latest,c.persistenceEarliestSeconds=:earliestSeconds,c.persistenceEarliestNano=:earliestNano,c.persistenceLatestSeconds=:latestSeconds,c.persistenceLatestNano=:latestNano";

  @Override
  public int qualify(UUID id, long generation, UUID processId, Confirmation confirmation) {
    return confirmation(
            update(
                "update CapitalCandidate c set c.status='QUALIFIED',c.qualifiedAt=:acknowledged,"
                    + CONFIRMATION
                    + " where c.id=:id and c.generation=:generation and c.processId=:process and c.status='UNACCEPTED'"),
            confirmation)
        .setParameter("acknowledged", confirmation.acknowledgedAt())
        .setParameter("id", id)
        .setParameter("generation", generation)
        .setParameter("process", processId)
        .executeUpdate();
  }

  @Override
  public void reject(UUID id, String reason) {
    update(
            "update CapitalCandidate c set c.status='REJECTED',c.qualificationError=:reason where c.id=:id and c.status='UNACCEPTED'")
        .setParameter("reason", reason)
        .setParameter("id", id)
        .executeUpdate();
  }

  @Override
  public void reject(UUID id, String reason, Confirmation confirmation) {
    confirmation(
            update(
                "update CapitalCandidate c set c.status='REJECTED',c.qualificationError=:reason,"
                    + CONFIRMATION
                    + " where c.id=:id and c.status='UNACCEPTED'"),
            confirmation)
        .setParameter("reason", reason)
        .setParameter("id", id)
        .executeUpdate();
  }

  @Override
  public void rejectPending() {
    update(
            "update CapitalCandidate c set c.status='REJECTED',c.qualificationError=:reason where c.status='UNACCEPTED'")
        .setParameter("reason", "Перезапуск до подтверждения своевременности долговечной записи")
        .executeUpdate();
  }

  private Query update(String jpql) {
    // Preserve JDBC visibility and the caller's lock/flush order.
    return em.createQuery(jpql).setFlushMode(FlushModeType.COMMIT);
  }

  private static Query confirmation(Query query, Confirmation value) {
    return query
        .setParameter("elapsed", value.elapsedNanos())
        .setParameter("earliest", value.earliest())
        .setParameter("latest", value.latest())
        .setParameter("earliestSeconds", seconds(value.earliest()))
        .setParameter("earliestNano", nanos(value.earliest()))
        .setParameter("latestSeconds", seconds(value.latest()))
        .setParameter("latestNano", nanos(value.latest()));
  }

  private static Long seconds(Instant value) {
    return value == null ? null : value.getEpochSecond();
  }

  private static Integer nanos(Instant value) {
    return value == null ? null : value.getNano();
  }
}
