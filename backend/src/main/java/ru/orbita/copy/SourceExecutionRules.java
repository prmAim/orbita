package ru.orbita.copy;

import java.util.*;
import ru.orbita.broker.BrokerGateway.SourceExecution;
import ru.orbita.persistence.PostgresTimestampPrecision;

/** Domain rules evaluated from supplied values, without I/O or transactions. */
public final class SourceExecutionRules {
  private SourceExecutionRules() {}

  static boolean aliasEventMatches(SourceExecutionState event, SourceExecution execution) {
    return event.accountId.equals(execution.accountId())
        && (knownOrderMatches(execution.sourceOrderId(), event.sourceOrderId)
            || ("RECEIVED".equals(event.disposition) && event.sourceOrderId.isBlank()))
        && event.instrumentId.equals(execution.instrumentId())
        && event.side.equals(execution.side().name())
        && event.lots.compareTo(execution.lots()) == 0
        && event.price.compareTo(execution.price()) == 0
        && event.currency.equalsIgnoreCase(execution.currency())
        && (event.executedAt == null
            || Objects.equals(
                PostgresTimestampPrecision.normalize(event.executedAt),
                PostgresTimestampPrecision.normalize(execution.executedAt())));
  }

  static boolean aliasPairMatches(SourceExecution raw, SourceExecution canonical) {
    return raw != null
        && raw.accountId().equals(canonical.accountId())
        && !raw.tradeId().isBlank()
        && knownOrderMatches(raw.sourceOrderId(), canonical.sourceOrderId())
        && raw.instrumentId().equals(canonical.instrumentId())
        && raw.side() == canonical.side()
        && raw.lots().compareTo(canonical.lots()) == 0
        && raw.price().compareTo(canonical.price()) == 0
        && raw.currency().equalsIgnoreCase(canonical.currency())
        && Objects.equals(
            PostgresTimestampPrecision.normalize(raw.executedAt()),
            PostgresTimestampPrecision.normalize(canonical.executedAt()));
  }

  static boolean knownOrderMatches(String incoming, String stored) {
    return incoming != null && (incoming.isBlank() || incoming.equals(stored));
  }

  static String aliasFingerprint(SourceExecution execution) {
    try {
      var digest = java.security.MessageDigest.getInstance("SHA-256");
      var values =
          List.of(
              execution.accountId(),
              execution.instrumentId(),
              execution.side().name(),
              execution.lots().stripTrailingZeros().toPlainString(),
              execution.price().stripTrailingZeros().toPlainString(),
              execution.currency().toUpperCase(Locale.ROOT),
              execution.executedAt() == null ? "" : execution.executedAt().toString());
      for (String value : values) {
        byte[] encoded = value.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        digest.update(java.nio.ByteBuffer.allocate(Integer.BYTES).putInt(encoded.length).array());
        digest.update(encoded);
      }
      return HexFormat.of().formatHex(digest.digest());
    } catch (java.security.NoSuchAlgorithmException impossible) {
      throw new IllegalStateException("SHA-256 is unavailable", impossible);
    }
  }

  static boolean same(SourceExecutionState e, SourceExecution other) {
    return sameExceptTime(e, other)
        && Objects.equals(
            PostgresTimestampPrecision.normalize(e.executedAt),
            PostgresTimestampPrecision.normalize(other.executedAt()));
  }

  static boolean sameExceptTime(SourceExecutionState e, SourceExecution other) {
    return e.sourceOrderId.equals(other.sourceOrderId())
        && e.instrumentId.equals(other.instrumentId())
        && e.side.equals(other.side().name())
        && e.lots.compareTo(other.lots()) == 0
        && e.price.compareTo(other.price()) == 0
        && e.currency.equalsIgnoreCase(other.currency());
  }

  static String normalizeCurrency(String currency) {
    return currency.toUpperCase(Locale.ROOT);
  }

  static void validate(SourceExecution e, String sourceAccount) {
    if (!Objects.equals(sourceAccount, e.accountId())
        || e.tradeId() == null
        || e.tradeId().isBlank()
        || e.sourceOrderId() == null
        || e.sourceOrderId().isBlank()
        || e.instrumentId() == null
        || e.instrumentId().isBlank()
        || e.side() == null
        || e.lots() == null
        || e.lots().signum() <= 0
        || e.price() == null
        || e.price().signum() <= 0
        || e.receivedAt() == null
        || e.currency() == null)
      throw new IllegalArgumentException("Incomplete execution identity or wrong source account");
  }
}
