package ru.orbita.copy;

import java.util.*;
import ru.orbita.journal.JournalEntry;

/** Persistence port; managed rows participate in the service transaction. */
public interface AcceptanceRepository {
  List<SourceExecutionState> acceptedPrefix(String account, String order, long sequence);

  List<ShadowCheck> recentChecks();

  long liveAcceptanceRecords(String intentId);

  List<CopyIntent> liveCandidates();

  String savedHistory(String executionId);

  long successfulChecks(String executionId, String version);

  SourceExecutionState firstAcceptedExecution(String side);

  SourceExecutionState execution(String id);

  void addCheck(ShadowCheck value);

  void appendJournal(JournalEntry value);
}
