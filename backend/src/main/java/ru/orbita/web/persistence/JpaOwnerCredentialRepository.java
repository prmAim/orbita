package ru.orbita.web.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.FlushModeType;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import ru.orbita.web.OwnerCredentialRepository;

@Repository
public class JpaOwnerCredentialRepository implements OwnerCredentialRepository {
  private final EntityManager em;
  private final JdbcTemplate db;

  public JpaOwnerCredentialRepository(EntityManager em, JdbcTemplate db) {
    this.em = em;
    this.db = db;
  }

  @Override
  public List<Credential> findConfigured() {
    return em
        .createQuery(
            "select c.passwordHash,c.generation from OwnerCredential c where c.singleton=true and c.passwordHash is not null",
            Object[].class)
        .setFlushMode(FlushModeType.COMMIT)
        .getResultList()
        .stream()
        .map(row -> new Credential((String) row[0], (Long) row[1]))
        .toList();
  }

  @Override
  public long generation() {
    return em.createQuery(
            "select c.generation from OwnerCredential c where c.singleton=true", Long.class)
        .setFlushMode(FlushModeType.COMMIT)
        .getSingleResult();
  }

  @Override
  public void lock() {
    replace(null);
  }

  @Override
  public void replace(String hash) {
    // Atomic database increment and transaction timestamp preserve concurrent revocation semantics.
    em.createQuery(
            "update OwnerCredential c set c.passwordHash=:hash,c.generation=c.generation+1,c.changedAt=current_timestamp where c.singleton=true")
        .setFlushMode(FlushModeType.COMMIT)
        .setParameter("hash", hash)
        .executeUpdate();
  }

  @Override
  public void notifyRevocation(long generation) {
    // PostgreSQL delivers this only when the caller's shared JPA/JDBC transaction commits.
    db.queryForObject(
        "select pg_notify('orbita_access_changed',?)", Object.class, Long.toString(generation));
  }
}
