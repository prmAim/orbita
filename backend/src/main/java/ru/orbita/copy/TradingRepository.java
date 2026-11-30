package ru.orbita.copy;

import java.util.*;
import ru.orbita.control.InstrumentState;
import ru.orbita.journal.JournalEntry;

/** Persistence port; managed rows participate in the application service transaction. */
public interface TradingRepository {
  record QueuePosition(long prioritySequence, UUID id) {}

  List<BrokerFill> fills(UUID id);

  List<CopyIntent> intents(Set<String> states);

  long waitingOppositeIntents(String instrument, String side);

  long reservedLots(String instrument);

  List<CopyIntent> instrumentIntents(String instrument, Set<String> states);

  long executionsRequiringRecovery(String instrument);

  List<CopyIntent> moneyReservations(String currency);

  List<CopyIntent> waitingHighWater();

  long countIntents(Set<String> states);

  List<CopyIntent> pendingCommissions();

  List<UUID> reconciliationIds(Set<String> states);

  List<CopyIntent> unsentIntents();

  List<CopyIntent> waitingPage(QueuePosition after, QueuePosition highWater, int limit);

  CopyIntent lockIntent(UUID id);

  CopyIntent intent(UUID id);

  InstrumentState instrument(String id);

  BrokerFill fill(String id);

  MirrorPosition lockPosition(String id);

  HoldingAllocation allocation(String id);

  void addBrokerFill(BrokerFill value);

  void addCopyIntent(CopyIntent value);

  void addHoldingAllocation(HoldingAllocation value);

  void appendJournal(JournalEntry value);

  void addMirrorPosition(MirrorPosition value);
}
