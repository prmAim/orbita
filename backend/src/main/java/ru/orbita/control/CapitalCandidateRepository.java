package ru.orbita.control;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Candidate storage; transaction boundaries and commit acknowledgement belong to the service. */
public interface CapitalCandidateRepository {
  void insert(Candidate candidate);

  Optional<Values> accepted(UUID id);

  int qualify(UUID id, long generation, UUID processId, Confirmation confirmation);

  void reject(UUID id, String reason);

  void reject(UUID id, String reason, Confirmation confirmation);

  void rejectPending();

  record Values(BigDecimal coefficient, BigInteger numerator, BigInteger denominator) {}

  record Candidate(
      UUID id,
      long generation,
      String kind,
      UUID processId,
      BigDecimal sourceCapital,
      BigDecimal mirrorCapital,
      Values values,
      Instant firstRequestAt,
      long firstRequestNanos,
      long sourceReplyNanos,
      long mirrorReplyNanos) {}

  record Confirmation(
      long elapsedNanos, Instant acknowledgedAt, Instant earliest, Instant latest) {}
}
