package ru.orbita.control;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import ru.orbita.broker.BrokerGateway.CapitalEvidence;
import ru.orbita.copy.Rational;

/** Timed durable capital values are distinct from their later accepted reference. */
@Service
public class CapitalCandidateService {
  private final CapitalCandidateRepository repository;
  private final Clock clock;
  private final TimeAuthority time;
  private final TransactionTemplate staging;
  private final UUID processId = UUID.randomUUID();

  public CapitalCandidateService(
      CapitalCandidateRepository repository,
      Clock clock,
      TimeAuthority time,
      PlatformTransactionManager manager) {
    this.repository = repository;
    this.clock = clock;
    this.time = time;
    staging = new TransactionTemplate(manager);
    staging.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
  }

  public record Values(BigDecimal coefficient, BigInteger numerator, BigInteger denominator) {}

  public record Receipt(
      UUID id,
      Values values,
      long commitAckElapsedNanos,
      Instant acknowledgedAt,
      Instant persistenceEarliest,
      Instant persistenceLatest) {}

  /** This is the only write of the numeric candidate. It never changes the accepted pointer. */
  public Receipt stage(
      ControlService.Attempt attempt, CapitalEvidence source, CapitalEvidence mirror) {
    Rational ratio = Rational.ratio(mirror.totalRub(), source.totalRub());
    Values values = new Values(ratio.decimal(50), ratio.numerator(), ratio.denominator());
    Instant lower =
        staging.execute(
            status -> {
              repository.insert(
                  new CapitalCandidateRepository.Candidate(
                      attempt.id(),
                      attempt.generation(),
                      attempt.kind(),
                      processId,
                      source.totalRub(),
                      mirror.totalRub(),
                      new CapitalCandidateRepository.Values(
                          values.coefficient(), values.numerator(), values.denominator()),
                      attempt.firstRequestAt(),
                      attempt.firstRequestNanos(),
                      attempt.sourceReplyNanos(),
                      attempt.mirrorReplyNanos()));
              return time.bound().map(ClockEvidence.Bound::earliest).orElse(null);
            });
    long acknowledgedNanos = System.nanoTime();
    Instant acknowledgedAt = clock.instant();
    Instant upper = time.bound().map(ClockEvidence.Bound::latest).orElse(null);
    return new Receipt(
        attempt.id(),
        values,
        acknowledgedNanos - attempt.firstRequestNanos(),
        acknowledgedAt,
        lower,
        upper);
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public Values accepted(ControlState state) {
    if (state.activeCapitalCandidateId == null)
      return new Values(state.coefficient, state.ratioNumerator, state.ratioDenominator);
    return repository
        .accepted(state.activeCapitalCandidateId)
        .map(values -> new Values(values.coefficient(), values.numerator(), values.denominator()))
        .orElseThrow(
            () ->
                new IllegalStateException(
                    "Принятый коэффициент не подтверждён долговечной записью"));
  }

  /** Qualify only an acknowledged write from this process, in the pointer-promotion transaction. */
  @Transactional(propagation = Propagation.MANDATORY)
  public void qualify(ControlService.Attempt attempt, Receipt receipt) {
    if (receipt.commitAckElapsedNanos() < 0
        || receipt.commitAckElapsedNanos() > java.time.Duration.ofSeconds(5).toNanos())
      throw new IllegalStateException("Запись кандидата не подтверждена за 5 секунд");
    int updated =
        repository.qualify(receipt.id(), attempt.generation(), processId, confirmation(receipt));
    if (updated != 1)
      throw new IllegalStateException(
          "Кандидат коэффициента уже отклонён или относится к другой попытке");
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public void reject(UUID id, String reason) {
    repository.reject(id, reason);
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public void reject(Receipt receipt, String reason) {
    repository.reject(receipt.id(), reason, confirmation(receipt));
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public void rejectPending() {
    repository.rejectPending();
  }

  private static CapitalCandidateRepository.Confirmation confirmation(Receipt receipt) {
    return new CapitalCandidateRepository.Confirmation(
        receipt.commitAckElapsedNanos(),
        receipt.acknowledgedAt(),
        receipt.persistenceEarliest(),
        receipt.persistenceLatest());
  }
}
