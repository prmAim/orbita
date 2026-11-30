package ru.orbita.operations.persistence;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.*;
import java.util.function.Consumer;
import org.springframework.stereotype.Repository;
import ru.orbita.operations.MigrationRepository;

@Repository
public class JpaMigrationRepository implements MigrationRepository {
  private final EntityManager em;

  public JpaMigrationRepository(EntityManager em) {
    this.em = em;
  }

  @Override
  public boolean liveAccepted() {
    return em.createQuery("select c.liveAccepted from ControlState c where c.id=1", Boolean.class)
        .setFlushMode(FlushModeType.COMMIT)
        .getSingleResult();
  }

  @Override
  public long journalBoundary() {
    return em.createQuery("select coalesce(max(j.id),0) from JournalEntry j", Long.class)
        .setFlushMode(FlushModeType.COMMIT)
        .getSingleResult();
  }

  @Override
  public void visitJournal(long boundary, Consumer<JournalEntry> visitor) {
    // The application owns the repeatable-read snapshot; never leak its stream to callers.
    try (var rows =
        em.createQuery(
                "select j.id,j.occurredAt,j.category,j.instrument,j.detail from JournalEntry j where j.id<=:boundary order by j.id",
                Object[].class)
            .setParameter("boundary", boundary)
            .setFlushMode(FlushModeType.COMMIT)
            .getResultStream()) {
      rows.forEach(
          row ->
              visitor.accept(
                  new JournalEntry(
                      (Long) row[0],
                      (Instant) row[1],
                      (String) row[2],
                      (String) row[3],
                      (String) row[4])));
    }
  }

  @Override
  public void saveVerification(String executionId, VerificationRecord proof) {
    var entity = new MigrationVerificationEntity(executionId, proof);
    em.persist(entity);
    em.flush();
    em.detach(entity);
  }

  @Override
  public List<VerificationRecord> verifications() {
    return em
        .createQuery(
            "select v.id,v.checkedAt,v.manifestHash,v.journalMatches,v.settingsMatch,v.executionMatches,v.calculationMatches,v.detail from MigrationVerification v order by v.checkedAt desc,v.id desc",
            Object[].class)
        .setFlushMode(FlushModeType.COMMIT)
        .setMaxResults(100)
        .getResultList()
        .stream()
        .map(
            row ->
                new VerificationRecord(
                    (UUID) row[0],
                    (Instant) row[1],
                    (String) row[2],
                    (Boolean) row[3],
                    (Boolean) row[4],
                    (Boolean) row[5],
                    (Boolean) row[6],
                    (String) row[7]))
        .toList();
  }
}
