package ru.orbita.control.persistence;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import ru.orbita.control.CapitalCandidateRepository.Candidate;

@Entity(name = "CapitalCandidate")
@Table(name = "capital_candidate")
public class CapitalCandidateEntity {
  @Id UUID id;
  long generation;
  String kind;
  UUID processId;

  @Column(columnDefinition = "numeric")
  BigDecimal sourceCapital;

  @Column(columnDefinition = "numeric")
  BigDecimal mirrorCapital;

  @Column(precision = 100, scale = 50)
  BigDecimal coefficient;

  @Column(precision = 200, scale = 0)
  BigDecimal ratioNumerator;

  @Column(precision = 200, scale = 0)
  BigDecimal ratioDenominator;

  Instant firstRequestAt;
  long firstRequestNanos;
  long sourceReplyNanos;
  long mirrorReplyNanos;
  String status = "UNACCEPTED";
  Long commitAckElapsedNanos;
  Instant persistenceEarliest;
  Instant persistenceLatest;
  Long persistenceEarliestSeconds;
  Integer persistenceEarliestNano;
  Long persistenceLatestSeconds;
  Integer persistenceLatestNano;
  Instant qualifiedAt;

  @Column(columnDefinition = "text")
  String qualificationError;

  protected CapitalCandidateEntity() {}

  CapitalCandidateEntity(Candidate candidate) {
    id = candidate.id();
    generation = candidate.generation();
    kind = candidate.kind();
    processId = candidate.processId();
    sourceCapital = candidate.sourceCapital();
    mirrorCapital = candidate.mirrorCapital();
    coefficient = candidate.values().coefficient();
    ratioNumerator = new BigDecimal(candidate.values().numerator());
    ratioDenominator = new BigDecimal(candidate.values().denominator());
    firstRequestAt = candidate.firstRequestAt();
    firstRequestNanos = candidate.firstRequestNanos();
    sourceReplyNanos = candidate.sourceReplyNanos();
    mirrorReplyNanos = candidate.mirrorReplyNanos();
  }
}
