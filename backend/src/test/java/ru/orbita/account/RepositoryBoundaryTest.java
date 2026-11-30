package ru.orbita.account;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RepositoryBoundaryTest {
  @org.junit.jupiter.api.Test
  void entireCopyPackageIsFreeOfOrmAndJdbcDependencies() throws Exception {
    var resources =
        new org.springframework.core.io.support.PathMatchingResourcePatternResolver()
            .getResources("classpath*:ru/orbita/copy/*.class");
    assertThat(resources).isNotEmpty();
    for (var resource : resources) {
      // Test classes share the package; only production classes belong to this boundary.
      if (resource.getURL().toString().contains("test-classes")) continue;
      try (var input = resource.getInputStream()) {
        assertThat(new String(input.readAllBytes(), StandardCharsets.ISO_8859_1))
            .as(resource.getFilename())
            .doesNotContain(
                "jakarta/persistence/",
                "org/hibernate/",
                "org/springframework/jdbc/",
                "java/sql/",
                "ru/orbita/copy/persistence/");
      }
    }
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "ru.orbita.account.AccountReadService",
        "ru.orbita.account.AccountProjection",
        "ru.orbita.operations.MigrationService",
        "ru.orbita.account.AccountReadRepository",
        "ru.orbita.account.AccountLedgerRepository",
        "ru.orbita.operations.MigrationRepository",
        "ru.orbita.notifications.NotificationService",
        "ru.orbita.notifications.NotificationRepository",
        "ru.orbita.broker.BrokerConnectivityService",
        "ru.orbita.broker.BrokerConnectivityRepository",
        "ru.orbita.web.OwnerCredentials",
        "ru.orbita.web.OwnerCredentialRepository",
        "ru.orbita.control.ControlService",
        "ru.orbita.control.CapitalCandidateService",
        "ru.orbita.control.ControlRepository",
        "ru.orbita.control.ControlState",
        "ru.orbita.control.InstrumentState",
        "ru.orbita.control.CapitalCandidateRepository",
        "ru.orbita.copy.CopyService",
        "ru.orbita.copy.TradingService",
        "ru.orbita.copy.CopyRepository",
        "ru.orbita.copy.SourceExecutionAlias",
        "ru.orbita.copy.SourceExecutionAliasId",
        "ru.orbita.copy.BrokerFill",
        "ru.orbita.copy.ShadowCheck",
        "ru.orbita.copy.IncomingReceipt",
        "ru.orbita.copy.MirrorTradeReceipt",
        "ru.orbita.copy.SourceExecutionState",
        "ru.orbita.copy.HoldingAllocation",
        "ru.orbita.copy.CopyIntent",
        "ru.orbita.copy.MirrorPosition",
        "ru.orbita.copy.TradingRepository",
        "ru.orbita.copy.ReconciliationService",
        "ru.orbita.copy.PositionRecoveryService",
        "ru.orbita.copy.ReconciliationRepository",
        "ru.orbita.copy.PositionRecoveryRepository",
        "ru.orbita.copy.ManualReconciliationService",
        "ru.orbita.copy.AcceptanceService",
        "ru.orbita.copy.ManualReconciliationRepository",
        "ru.orbita.copy.AcceptanceRepository",
        "ru.orbita.copy.SourceFeedRepository",
        "ru.orbita.copy.OrderEvidenceRepository",
        "ru.orbita.copy.DurableSourceFeedJournal",
        "ru.orbita.copy.OrderEvidenceJournal"
      })
  void applicationAndPortsDoNotDependOnPersistenceImplementations(String name) throws Exception {
    var type = Class.forName(name);
    try (var bytes = type.getResourceAsStream("/" + name.replace('.', '/') + ".class")) {
      assertThat(bytes).isNotNull();
      assertThat(new String(bytes.readAllBytes(), StandardCharsets.ISO_8859_1))
          .doesNotContain(
              "org/springframework/jdbc/",
              "java/sql/",
              "jakarta/persistence/",
              "ru/orbita/account/persistence/",
              "ru/orbita/operations/persistence/",
              "ru/orbita/notifications/persistence/",
              "ru/orbita/broker/persistence/",
              "ru/orbita/web/persistence/",
              "ru/orbita/control/persistence/",
              "ru/orbita/copy/persistence/");
    }
  }
}
