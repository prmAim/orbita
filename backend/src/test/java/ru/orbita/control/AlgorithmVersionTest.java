package ru.orbita.control;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Arrays;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AlgorithmVersionTest {
  @ParameterizedTest
  @ValueSource(
      strings = {
        "ru/orbita/journal/JournalEntry.class",
        "ru/orbita/journal/persistence/JournalEntryEntity.class",
        "ru/orbita/control/ControlRepository.class",
        "ru/orbita/copy/OrderExecutionRules.class",
        "ru/orbita/copy/SourceExecutionRules.class",
        "ru/orbita/copy/BuyResourceRules.class",
        "ru/orbita/copy/ManualPositionRules.class",
        "ru/orbita/copy/PositionReconciliationRules.class",
        "ru/orbita/copy/RecoveryTargets.class",
        "ru/orbita/copy/AcceptanceRules.class",
        "ru/orbita/control/CapitalEvidenceRules.class",
        "ru/orbita/control/ControlState.class",
        "ru/orbita/control/InstrumentState.class",
        "ru/orbita/control/persistence/ControlStateEntity.class",
        "ru/orbita/control/persistence/InstrumentStateEntity.class",
        "ru/orbita/control/CapitalCandidateRepository.class",
        "ru/orbita/control/persistence/JpaControlRepository.class",
        "ru/orbita/control/persistence/JpaCapitalCandidateRepository.class",
        "ru/orbita/control/persistence/CapitalCandidateEntity.class",
        "ru/orbita/copy/CopyRepository.class",
        "ru/orbita/copy/SourceExecutionAlias.class",
        "ru/orbita/copy/SourceExecutionAliasId.class",
        "ru/orbita/copy/persistence/SourceExecutionAliasEntity.class",
        "ru/orbita/copy/persistence/SourceExecutionAliasKey.class",
        "ru/orbita/copy/BrokerFill.class",
        "ru/orbita/copy/ShadowCheck.class",
        "ru/orbita/copy/persistence/BrokerFillEntity.class",
        "ru/orbita/copy/persistence/ShadowCheckEntity.class",
        "ru/orbita/copy/IncomingReceipt.class",
        "ru/orbita/copy/persistence/IncomingReceiptEntity.class",
        "ru/orbita/copy/MirrorTradeReceipt.class",
        "ru/orbita/copy/persistence/MirrorTradeReceiptEntity.class",
        "ru/orbita/copy/SourceExecutionState.class",
        "ru/orbita/copy/HoldingAllocation.class",
        "ru/orbita/copy/persistence/SourceExecutionEntity.class",
        "ru/orbita/copy/persistence/HoldingAllocationEntity.class",
        "ru/orbita/copy/CopyIntent.class",
        "ru/orbita/copy/MirrorPosition.class",
        "ru/orbita/copy/persistence/CopyIntentEntity.class",
        "ru/orbita/copy/persistence/MirrorPositionEntity.class",
        "ru/orbita/copy/TradingRepository.class",
        "ru/orbita/copy/persistence/JpaCopyRepository.class",
        "ru/orbita/copy/persistence/JpaTradingRepository.class",
        "ru/orbita/copy/ReconciliationRepository.class",
        "ru/orbita/copy/PositionRecoveryRepository.class",
        "ru/orbita/copy/persistence/JpaReconciliationRepository.class",
        "ru/orbita/copy/persistence/JpaPositionRecoveryRepository.class",
        "ru/orbita/copy/AcceptanceRepository.class",
        "ru/orbita/copy/ManualReconciliationRepository.class",
        "ru/orbita/copy/persistence/JpaAcceptanceRepository.class",
        "ru/orbita/copy/persistence/JpaManualReconciliationRepository.class",
        "ru/orbita/copy/SourceFeedRepository.class",
        "ru/orbita/copy/OrderEvidenceRepository.class",
        "ru/orbita/copy/persistence/JpaSourceFeedRepository.class",
        "ru/orbita/copy/persistence/JpaOrderEvidenceRepository.class"
      })
  void persistenceArtifactChangesInvalidateShadowQualification(String artifact) throws Exception {
    String baseline = new AlgorithmVersion().current();
    ClassLoader loader =
        new ClassLoader(getClass().getClassLoader()) {
          @Override
          protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            synchronized (getClassLoadingLock(name)) {
              if (!name.startsWith("ru.orbita.")) return super.loadClass(name, resolve);
              Class<?> type = findLoadedClass(name);
              if (type == null) {
                try (var input =
                    getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
                  if (input == null) throw new ClassNotFoundException(name);
                  byte[] bytes = input.readAllBytes();
                  type = defineClass(name, bytes, 0, bytes.length);
                } catch (IOException error) {
                  throw new ClassNotFoundException(name, error);
                }
              }
              if (resolve) resolveClass(type);
              return type;
            }
          }

          @Override
          public InputStream getResourceAsStream(String name) {
            if (!name.equals(artifact)) return super.getResourceAsStream(name);
            // Alter only the bytes observed by the fingerprint, not the executable class
            // definition.
            try (var input = super.getResourceAsStream(name)) {
              byte[] original = input.readAllBytes();
              return new ByteArrayInputStream(Arrays.copyOf(original, original.length + 1));
            } catch (IOException error) {
              throw new UncheckedIOException(error);
            }
          }
        };
    Class<?> type = loader.loadClass(AlgorithmVersion.class.getName());
    String changed = (String) type.getMethod("current").invoke(type.getConstructor().newInstance());
    assertThat(changed).isNotEqualTo(baseline);
  }
}
