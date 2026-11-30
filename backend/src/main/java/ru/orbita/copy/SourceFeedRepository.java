package ru.orbita.copy;

import java.util.List;

/** Storage for source arrival facts; transaction and admission rules belong to the journal. */
public interface SourceFeedRepository {
  List<SourceExecutionState> pendingTimestampRecovery();

  IncomingReceipt receipt(String key);

  void addReceipt(IncomingReceipt receipt);
}
