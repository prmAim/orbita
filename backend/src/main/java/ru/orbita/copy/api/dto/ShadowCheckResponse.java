package ru.orbita.copy.api.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import ru.orbita.copy.ShadowCheck;

public record ShadowCheckResponse(
    UUID id,
    String executionId,
    String algorithmVersion,
    String side,
    Instant checkedAt,
    boolean executionMatches,
    boolean calculationMatches,
    String detail,
    BigDecimal replayContribution,
    Long replayNewLots) {
  public static ShadowCheckResponse from(ShadowCheck.View value) {
    return new ShadowCheckResponse(
        value.id(),
        value.executionId(),
        value.algorithmVersion(),
        value.side(),
        value.checkedAt(),
        value.executionMatches(),
        value.calculationMatches(),
        value.detail(),
        value.replayContribution(),
        value.replayNewLots());
  }
}
