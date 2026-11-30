package ru.orbita.copy;

import java.util.*;
import ru.orbita.journal.JournalEntry;

/** Persistence port; managed rows participate in the service transaction. */
public interface ManualReconciliationRepository {
  List<MirrorTradeReceipt> copiedHoldingReceipts(String instrument);

  List<CopyIntent> executedIntents(String instrument);

  List<SourceExecutionState> orderedExecutions(String instrument);

  long unresolvedIntents(String instrument);

  long recordedFills(String tradeId);

  MirrorTradeReceipt receipt(String id);

  MirrorPosition lockPosition(String instrument);

  void addPosition(MirrorPosition value);

  void addReceipt(MirrorTradeReceipt value);

  void appendJournal(JournalEntry value);
}
