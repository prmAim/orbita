package ru.orbita.copy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import ru.orbita.broker.BrokerGateway.*;

/** Domain rules evaluated from supplied values, without I/O or transactions. */
public final class BuyResourceRules {
  private BuyResourceRules() {}

  static boolean sameAmounts(Map<UUID, BigDecimal> first, Map<UUID, BigDecimal> second) {
    if (!first.keySet().equals(second.keySet())) return false;
    for (UUID id : first.keySet()) if (first.get(id).compareTo(second.get(id)) != 0) return false;
    return true;
  }

  static boolean sameBuySnapshot(ResourceEvidence full, ResourceEvidence candidate) {
    return Objects.equals(full.accountId(), candidate.accountId())
        && Objects.equals(full.instrument(), candidate.instrument())
        && full.buyMaxLots() == candidate.buyMaxLots()
        && full.sellMaxLots() == candidate.sellMaxLots()
        && full.ownMoney().compareTo(candidate.ownMoney()) == 0
        && full.additionalCommissionReserve().compareTo(candidate.additionalCommissionReserve())
            == 0
        && sameAmounts(full.bankReflectedReservations(), candidate.bankReflectedReservations());
  }

  static boolean buyAffordable(
      long lots,
      Instrument instrument,
      BigDecimal limit,
      ResourceEvidence quote,
      BigDecimal reserved) {
    if (lots == 0) return true;
    BigDecimal principal =
        limit.multiply(BigDecimal.valueOf(instrument.lotSize())).multiply(BigDecimal.valueOf(lots));
    BigDecimal fees = quote.preliminaryCommission().add(quote.additionalCommissionReserve());
    return principal.add(fees).compareTo(quote.ownMoney().subtract(reserved)) <= 0;
  }

  static BigDecimal buyTotalCost(
      long lots, Instrument instrument, BigDecimal limit, ResourceEvidence quote) {
    return limit
        .multiply(BigDecimal.valueOf(instrument.lotSize()))
        .multiply(BigDecimal.valueOf(lots))
        .add(quote.preliminaryCommission())
        .add(quote.additionalCommissionReserve());
  }

  static boolean recordNondecreasingBuyCost(
      Map<Long, BigDecimal> observed, long lots, BigDecimal totalCost) {
    for (var entry : observed.entrySet()) {
      if ((entry.getKey() < lots && entry.getValue().compareTo(totalCost) > 0)
          || (entry.getKey() > lots && entry.getValue().compareTo(totalCost) < 0)) return false;
    }
    observed.put(lots, totalCost);
    return true;
  }

  static boolean qualified(
      ResourceEvidence evidence, Instrument expected, String currency, String account) {
    if (evidence == null
        || !evidence.qualified()
        || !account.equals(evidence.accountId())
        || !expected.equals(evidence.instrument())
        || currency == null
        || expected.currency() == null
        || !expected.currency().equalsIgnoreCase(currency)
        || evidence.ownMoney() == null
        || evidence.ownMoney().signum() < 0
        || evidence.buyMaxLots() < 0
        || evidence.sellMaxLots() < 0
        || evidence.preliminaryCommission() == null
        || evidence.preliminaryCommission().signum() < 0
        || evidence.additionalCommissionReserve() == null
        || evidence.additionalCommissionReserve().signum() < 0
        || evidence.requestStarted() == null
        || evidence.receivedAt() == null) return false;
    return true;
  }

  static boolean fresh(ResourceEvidence evidence, Instant now) {
    if (now.isBefore(evidence.requestStarted())
        || now.isAfter(evidence.requestStarted().plusSeconds(5))
        || evidence.receivedAt().isBefore(evidence.requestStarted())
        || evidence.receivedAt().isAfter(now)) return false;
    return true;
  }

  static BigDecimal unreflectedReservations(
      List<CopyIntent> reservations, ResourceEvidence resources) {
    BigDecimal reserved = BigDecimal.ZERO;
    for (var reservation : reservations) {
      BigDecimal reflected =
          resources.bankReflectedReservations().getOrDefault(reservation.id, BigDecimal.ZERO);
      if (reflected.signum() < 0 || reflected.compareTo(reservation.reservedMoney) > 0)
        throw new IllegalArgumentException("Unqualified bank reservation coverage");
      reserved = reserved.add(reservation.reservedMoney.subtract(reflected));
    }
    return reserved;
  }
}
