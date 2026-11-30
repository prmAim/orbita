package ru.orbita.control;

import static org.assertj.core.api.Assertions.*;

import java.math.BigDecimal;
import java.time.*;
import org.junit.jupiter.api.Test;
import ru.orbita.broker.BrokerGateway.CapitalEvidence;

class CapitalEvidenceRulesTest {
  @Test
  void replyGapAndCommitWindowAreInclusiveAndRejectNegativeTime() {
    assertThat(CapitalEvidenceRules.capitalTimingError(0, 3_000_000_000L, 5_000_000_000L)).isNull();
    assertThat(CapitalEvidenceRules.capitalTimingError(0, 3_000_000_001L, 5_000_000_000L))
        .isNotNull();
    assertThat(CapitalEvidenceRules.capitalTimingError(0, 1, 5_000_000_001L)).isNotNull();
    assertThat(CapitalEvidenceRules.capitalTimingError(1, 0, 1)).isNotNull();
    assertThat(CapitalEvidenceRules.capitalTimingError(0, 1, -1)).isNotNull();
  }

  @Test
  void persistenceIntervalMustNotCrossTwoAmMoscow() {
    var due = Instant.parse("2026-11-29T23:00:00Z");
    assertThat(CapitalEvidenceRules.latestDue(due)).isEqualTo(LocalDate.of(2026, 11, 30));
    assertThat(CapitalEvidenceRules.latestDue(due.minusNanos(1)))
        .isEqualTo(LocalDate.of(2026, 11, 29));
    assertThat(CapitalEvidenceRules.capitalChronologyError(due.minusNanos(1), due)).isNotNull();
    assertThat(CapitalEvidenceRules.capitalChronologyError(due, due)).isNull();
    assertThat(CapitalEvidenceRules.capitalChronologyError(null, due)).isNotNull();
    assertThat(CapitalEvidenceRules.capitalChronologyError(due, due.minusNanos(1))).isNotNull();
  }

  @Test
  void zeroMirrorCapitalAllowedButSourceMustBePositive() {
    var now = Instant.parse("2026-11-29T12:00:00Z");
    var source = new CapitalEvidence("source", BigDecimal.TEN, now, now, true, "");
    var mirror = new CapitalEvidence("mirror", BigDecimal.ZERO, now, now, true, "");
    assertThat(CapitalEvidenceRules.validatePair(source, mirror, now, "source", "mirror")).isNull();
    assertThat(CapitalEvidenceRules.validatePair(mirror, source, now, "mirror", "source"))
        .isNotNull();
    assertThat(CapitalEvidenceRules.validatePair(source, mirror, now, "wrong", "mirror"))
        .isNotNull();
    assertThat(
            CapitalEvidenceRules.validatePair(
                source, mirror, now.plusSeconds(5).plusNanos(1), "source", "mirror"))
        .isNotNull();
  }
}
