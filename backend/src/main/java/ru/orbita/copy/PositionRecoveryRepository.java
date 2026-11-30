package ru.orbita.copy;

import java.util.*;
import ru.orbita.journal.JournalEntry;

/** Persistence port; managed rows belong to the caller transaction. */
public interface PositionRecoveryRepository {
  long appliedManualLots(String cycle);

  /** Mutable result list: recovery appends newly persisted intents while processing the cycle. */
  List<CopyIntent> cycleIntents(List<String> ids);

  long unattributedManualReductions(String instrument);

  List<SourceExecutionState> orderedExecutions();

  MirrorPosition position(String id);

  void addIntent(CopyIntent value);

  void appendJournal(JournalEntry value);
}
