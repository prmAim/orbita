package ru.orbita.control;

import java.io.IOException;
import java.security.*;
import java.util.HexFormat;
import org.springframework.stereotype.Component;
import ru.orbita.copy.*;

/**
 * Bytecode fingerprint invalidates shadow qualification whenever the installed calculation changes.
 */
@Component
public class AlgorithmVersion {
  private final String fingerprint;

  public AlgorithmVersion() {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      var types = new java.util.TreeMap<String, Class<?>>();
      for (Class<?> type :
          new Class<?>[] {
            Rational.class,
            ru.orbita.journal.JournalEntry.class,
            ru.orbita.journal.persistence.JournalEntryEntity.class,
            ru.orbita.copy.OrderExecutionRules.class,
            ru.orbita.copy.SourceExecutionRules.class,
            ru.orbita.copy.BuyResourceRules.class,
            ru.orbita.copy.ManualPositionRules.class,
            ru.orbita.copy.PositionReconciliationRules.class,
            ru.orbita.copy.RecoveryTargets.class,
            ru.orbita.copy.AcceptanceRules.class,
            ru.orbita.control.CapitalEvidenceRules.class,
            CopyCalculation.class,
            TradePolicy.class,
            PositionRecovery.class,
            CopyService.class,
            PositionRecoveryService.class,
            TradingService.class,
            CopyRepository.class,
            ru.orbita.copy.SourceExecutionAlias.class,
            ru.orbita.copy.SourceExecutionAliasId.class,
            ru.orbita.copy.persistence.SourceExecutionAliasEntity.class,
            ru.orbita.copy.persistence.SourceExecutionAliasKey.class,
            ru.orbita.copy.BrokerFill.class,
            ru.orbita.copy.ShadowCheck.class,
            ru.orbita.copy.persistence.BrokerFillEntity.class,
            ru.orbita.copy.persistence.ShadowCheckEntity.class,
            ru.orbita.copy.IncomingReceipt.class,
            ru.orbita.copy.persistence.IncomingReceiptEntity.class,
            ru.orbita.copy.MirrorTradeReceipt.class,
            ru.orbita.copy.persistence.MirrorTradeReceiptEntity.class,
            ru.orbita.copy.SourceExecutionState.class,
            ru.orbita.copy.HoldingAllocation.class,
            ru.orbita.copy.persistence.SourceExecutionEntity.class,
            ru.orbita.copy.persistence.HoldingAllocationEntity.class,
            ru.orbita.copy.CopyIntent.class,
            ru.orbita.copy.MirrorPosition.class,
            ru.orbita.copy.persistence.CopyIntentEntity.class,
            ru.orbita.copy.persistence.MirrorPositionEntity.class,
            TradingRepository.class,
            ru.orbita.copy.persistence.JpaCopyRepository.class,
            ru.orbita.copy.persistence.JpaTradingRepository.class,
            OrderEvidenceJournal.class,
            ControlService.class,
            CapitalCandidateService.class,
            ControlRepository.class,
            ru.orbita.control.ControlState.class,
            ru.orbita.control.InstrumentState.class,
            ru.orbita.control.persistence.ControlStateEntity.class,
            ru.orbita.control.persistence.InstrumentStateEntity.class,
            CapitalCandidateRepository.class,
            ru.orbita.control.persistence.JpaControlRepository.class,
            ru.orbita.control.persistence.JpaCapitalCandidateRepository.class,
            ru.orbita.control.persistence.CapitalCandidateEntity.class,
            TimeAuthority.class,
            SourceCycles.class,
            ManualReconciliationService.class,
            AcceptanceService.class,
            AcceptanceRepository.class,
            ManualReconciliationRepository.class,
            ru.orbita.copy.persistence.JpaAcceptanceRepository.class,
            ru.orbita.copy.persistence.JpaManualReconciliationRepository.class,
            ReconciliationService.class,
            ReconciliationRepository.class,
            PositionRecoveryRepository.class,
            ru.orbita.copy.persistence.JpaReconciliationRepository.class,
            ru.orbita.copy.persistence.JpaPositionRecoveryRepository.class,
            DurableSourceFeedJournal.class,
            SourceFeedRepository.class,
            ru.orbita.copy.persistence.JpaSourceFeedRepository.class,
            OrderEvidenceRepository.class,
            ru.orbita.copy.persistence.JpaOrderEvidenceRepository.class,
            ClockEvidence.class,
            ru.orbita.broker.BrokerGateway.class,
            ru.orbita.broker.OrderSdkEvidence.class,
            ru.orbita.broker.BuyResourceRejectionClassifier.class,
            ru.orbita.broker.MirrorOrderParser.class,
            ru.orbita.broker.BrokerReceiptClock.class,
            ru.orbita.broker.BrokerQualifications.class,
            ru.orbita.broker.BrokerQualificationSettings.class,
            ru.orbita.broker.TInvestBrokerGateway.class,
            ru.orbita.broker.SourceFeedJournal.class,
            ru.orbita.time.QualifiedClockEvidenceFile.class,
            ru.orbita.valuation.RubValuation.class,
            ru.orbita.valuation.ExactRub.class,
            ru.orbita.valuation.QualifiedRateProvider.class,
            ru.orbita.valuation.QualifiedRateFileProvider.class
          }) collect(type, types);
      // The stream parser remains package-private to its broker module.
      collect(
          Class.forName("ru.orbita.broker.SourceExecutionFeed", false, getClass().getClassLoader()),
          types);
      collect(
          Class.forName("ru.orbita.broker.MirrorOrderFeed", false, getClass().getClassLoader()),
          types);
      for (Class<?> type : types.values()) {
        try (var input =
            type.getResourceAsStream("/" + type.getName().replace('.', '/') + ".class")) {
          if (input == null) throw new IllegalStateException("Missing calculation artifact");
          digest.update(type.getName().getBytes(java.nio.charset.StandardCharsets.UTF_8));
          digest.update(input.readAllBytes());
        }
      }
      fingerprint = HexFormat.of().formatHex(digest.digest());
    } catch (IOException | NoSuchAlgorithmException | ClassNotFoundException e) {
      throw new IllegalStateException("Cannot identify calculation artifact", e);
    }
  }

  private static void collect(Class<?> type, java.util.Map<String, Class<?>> types) {
    for (Class<?> member : type.getNestHost().getNestMembers())
      types.putIfAbsent(member.getName(), member);
  }

  public String current() {
    return fingerprint;
  }
}
