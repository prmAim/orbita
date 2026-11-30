package ru.orbita.copy;

import java.time.Instant;
import java.util.*;
import ru.orbita.journal.JournalEntry;

/**
 * Persistence port in the application transaction. Intent/position domain instances are tracked
 * within that transaction; other row types remain managed entities during the staged migration.
 */
public interface CopyRepository {
  List<String> aliasTargets(String account, String canonicalTradeId);

  List<JournalEntry> journal(long beforeId, int limit);

  List<HoldingAllocation> holdingAllocations();

  List<MirrorPosition> positions();

  List<CopyIntent> recentIntents();

  List<SourceExecutionState> acceptedExecutions(String order, String account, String id);

  List<SourceExecutionState> pendingExecutions();

  Instant latestExecutionTime(String instrument);

  SourceExecutionState execution(String id);

  IncomingReceipt receipt(String id);

  SourceExecutionAlias alias(SourceExecutionAliasId id);

  void addCopyIntent(CopyIntent value);

  void addIncomingReceipt(IncomingReceipt value);

  void appendJournal(JournalEntry value);

  void addSourceExecutionAlias(SourceExecutionAlias value);

  void addSourceExecution(SourceExecutionState value);

  void removeExecutionAndFlush(SourceExecutionState value);

  void removeReceiptAndFlush(IncomingReceipt value);

  void removeReceipt(IncomingReceipt value);
}
