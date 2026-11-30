package ru.orbita.copy;

import static org.assertj.core.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DomainRulesBoundaryTest {
  @ParameterizedTest
  @ValueSource(
      strings = {
        "ru.orbita.copy.SourceExecutionRules",
        "ru.orbita.copy.OrderExecutionRules",
        "ru.orbita.copy.BuyResourceRules",
        "ru.orbita.copy.ManualPositionRules",
        "ru.orbita.copy.PositionReconciliationRules",
        "ru.orbita.copy.RecoveryTargets",
        "ru.orbita.copy.AcceptanceRules",
        "ru.orbita.control.CapitalEvidenceRules"
      })
  void rulesDoNotDependOnSpringPersistenceOrApplicationServices(String name) throws Exception {
    for (var type : Class.forName(name).getNestMembers()) {
      try (var input =
          type.getResourceAsStream("/" + type.getName().replace('.', '/') + ".class")) {
        assertThat(input).isNotNull();
        assertThat(new String(input.readAllBytes(), StandardCharsets.ISO_8859_1))
            .doesNotContain(
                "org/springframework/",
                "jakarta/persistence/",
                "java/sql/",
                "org/hibernate/",
                "Repository",
                "Service",
                "java/time/Clock",
                "java/lang/System");
      }
    }
  }
}
