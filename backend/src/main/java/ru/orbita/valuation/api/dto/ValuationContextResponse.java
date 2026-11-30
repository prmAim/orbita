package ru.orbita.valuation.api.dto;

import ru.orbita.valuation.QualifiedRateFileProvider;

public record ValuationContextResponse(
    java.util.UUID sessionId, String collectorId, ValuationScopeResponse scope, String fileName) {
  public static ValuationContextResponse from(QualifiedRateFileProvider.Context value) {
    var scope = value.scope();
    return new ValuationContextResponse(
        value.sessionId(),
        value.collectorId(),
        new ValuationScopeResponse(
            scope.accountId(), scope.instrumentId(), scope.currency(), scope.purpose().name()),
        value.fileName());
  }
}
