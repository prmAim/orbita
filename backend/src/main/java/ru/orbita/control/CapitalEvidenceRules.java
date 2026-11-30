package ru.orbita.control;

import java.time.*;
import ru.orbita.broker.BrokerGateway.CapitalEvidence;

/** Domain rules evaluated from supplied values, without I/O or transactions. */
public final class CapitalEvidenceRules {
  private CapitalEvidenceRules() {}

  static String capitalTimingError(long sourceReplyNanos, long mirrorReplyNanos, long elapsed) {
    long gap = mirrorReplyNanos - sourceReplyNanos;
    if (gap < 0 || gap > Duration.ofSeconds(3).toNanos())
      return "Разрыв получения полных ответов превысил 3 секунды";
    if (elapsed < 0 || elapsed > Duration.ofSeconds(5).toNanos())
      return "Получение и сохранение оценок превысило 5 секунд";
    return null;
  }

  static String capitalChronologyError(Instant earliest, Instant latest) {
    if (earliest == null || latest == null || latest.isBefore(earliest))
      return "Не подтверждён UTC-интервал долговечного сохранения коэффициента";
    if (!latestDue(earliest).equals(latestDue(latest)))
      return "Интервал сохранения коэффициента пересекает 02:00 МСК; порядок относительно срока не подтверждён";
    return null;
  }

  static String validatePair(
      CapitalEvidence source,
      CapitalEvidence mirror,
      Instant now,
      String sourceAccount,
      String mirrorAccount) {
    if (source == null
        || mirror == null
        || !source.compositionConfirmed()
        || !mirror.compositionConfirmed()) return "Не подтверждён состав рублёвой оценки капитала";
    if ((source.receivedMonotonicNanos() == null) != (mirror.receivedMonotonicNanos() == null))
      return "Не подтверждена единая монотонная шкала ответов капитала";
    if (!sourceAccount.equals(source.accountId()) || !mirrorAccount.equals(mirror.accountId()))
      return "Оценки относятся к неверным счетам";
    if (source.totalRub() == null || source.totalRub().signum() <= 0)
      return "Капитал источника должен быть положительным";
    if (mirror.totalRub() == null || mirror.totalRub().signum() < 0)
      return "Капитал повторения отрицателен или неизвестен";
    if (source.requestStarted() == null
        || mirror.requestStarted() == null
        || source.receivedAt() == null
        || mirror.receivedAt() == null)
      return "Не подтверждены метки получения полных оценок капитала";
    Instant first =
        source.requestStarted().isBefore(mirror.requestStarted())
            ? source.requestStarted()
            : mirror.requestStarted();
    if (now.isBefore(first) || Duration.between(first, now).compareTo(Duration.ofSeconds(5)) > 0)
      return "Получение и сохранение оценок превысило 5 секунд";
    if (Duration.between(source.receivedAt(), mirror.receivedAt())
            .abs()
            .compareTo(Duration.ofSeconds(3))
        > 0) return "Разрыв получения оценок превысил 3 секунды";
    return null;
  }

  static LocalDate latestDue(Instant now) {
    var local = now.atZone(ZoneId.of("Europe/Moscow"));
    return local.toLocalTime().isBefore(LocalTime.of(2, 0))
        ? local.toLocalDate().minusDays(1)
        : local.toLocalDate();
  }
}
