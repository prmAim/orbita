package ru.orbita.copy;

import java.util.List;
import java.util.UUID;
import ru.orbita.journal.JournalEntry;

/**
 * Ordered receipt storage; decoding, correlation decisions and transactions stay in the journal.
 */
public interface OrderEvidenceRepository {
  void appendAndFlush(JournalEntry row);

  void append(JournalEntry row);

  long highWater();

  List<JournalEntry> pending(long after, long through);

  List<JournalEntry> history(String account, UUID requestId);

  boolean onlyOriginalMutation(UUID requestId);

  List<JournalEntry> latestReason(UUID requestId);

  /** Latest row per request, at most 201; null internalId omits the internal-order filter. */
  List<JournalEntry> links(String account, String exchangeId, String internalId);

  CopyIntent intent(UUID requestId);

  boolean applied(long sequence);
}
