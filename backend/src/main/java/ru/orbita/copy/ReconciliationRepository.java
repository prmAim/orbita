package ru.orbita.copy;

import java.util.*;

/** Persistence port; managed rows belong to the caller transaction. */
public interface ReconciliationRepository {
  long activeIntents(String id);

  List<MirrorPosition> positions();

  List<SourceExecutionState> sourceExecutions();

  List<UUID> acceptanceCandidates();

  MirrorPosition position(String id);

  void addPosition(MirrorPosition value);

  CopyIntent intent(UUID id);
}
