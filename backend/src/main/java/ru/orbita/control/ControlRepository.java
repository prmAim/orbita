package ru.orbita.control;

import java.time.Instant;
import java.util.List;

/**
 * Control persistence in the caller's transaction. Returned domain states are owned by the current
 * unit of work: mutations are tracked until commit. Keep them within the transaction and thread.
 * ORM entities and technical versions never cross this boundary.
 */
public interface ControlRepository {
  ControlState find();

  ControlState lock();

  List<InstrumentState> instruments();

  /** Called after locking the control singleton, including when the instrument does not exist. */
  InstrumentState lockInstrument(String id);

  void appendJournal(Instant at, String category, String instrument, String detail);

  long latestJournalId();

  List<String> journalDetailsAfter(String category, long boundary);

  long unreconciledAcceptanceAttempts();
}
