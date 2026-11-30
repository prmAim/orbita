package ru.orbita.copy.persistence;

import jakarta.persistence.EntityManager;
import java.util.*;
import org.springframework.stereotype.Repository;
import ru.orbita.copy.*;

/** Uses the caller persistence context; does not open transactions. */
@Repository
public class JpaSourceFeedRepository implements SourceFeedRepository {
  private final EntityManager em;

  public JpaSourceFeedRepository(EntityManager em) {
    this.em = em;
  }

  @Override
  public List<SourceExecutionState> pendingTimestampRecovery() {
    return em
        .createQuery(
            "from SourceExecutionEntity where executedAt is null and disposition='RECEIVED' order by receivedAt,id",
            SourceExecutionEntity.class)
        .getResultList()
        .stream()
        .map(SourceExecutionEntity::state)
        .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
  }

  @Override
  public IncomingReceipt receipt(String key) {
    return IncomingReceiptEntity.domain(em.find(IncomingReceiptEntity.class, key));
  }

  @Override
  public void addReceipt(IncomingReceipt receipt) {
    em.persist(new IncomingReceiptEntity(receipt));
  }
}
