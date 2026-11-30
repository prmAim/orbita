package ru.orbita.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ArchitectureGuardTest {
  @ParameterizedTest
  @CsvSource({
    "copy/NewRule, jakarta/persistence/Entity",
    "copy/NewRule$Nested, org/springframework/http/HttpHeaders",
    "copy/NewRule, ru/orbita/copy/TradingService",
    "copy/NewRule, ru/orbita/copy/TradingRepository",
    "copy/NewService, java/sql/Connection",
    "web/AccessEvents, org/postgresql/PGConnection",
    "copy/NewService, ru/orbita/copy/persistence/JpaTradingRepository",
    "copy/NewService, ru/orbita/copy/api/dto/ShadowCheckResponse",
    "copy/NewRepository, jakarta/persistence/EntityManager",
    "web/NewController, ru/orbita/copy/TradingRepository",
    "web/NewController, ru/orbita/copy/persistence/CopyIntentEntity",
    "operations/AnotherBackupService, org/springframework/jdbc/core/JdbcTemplate",
    "broker/SourceExecutionFeed, jakarta/persistence/EntityManager"
  })
  void rejectsForbiddenEdgesIncludingNewClasses(String source, String target) {
    assertThat(
            ArchitectureTest.violations(
                new ArchitectureTest.Bytecode("ru/orbita/" + source, Set.of(target))))
        .hasSize(1);
  }

  @ParameterizedTest
  @CsvSource({
    "copy/TradingService, ru/orbita/copy/TradingRepository",
    "copy/persistence/JpaTradingRepository, jakarta/persistence/EntityManager",
    "web/ControlController, ru/orbita/control/ControlService",
    "operations/BackupService, org/springframework/jdbc/core/JdbcTemplate",
    "web/persistence/PostgresAccessRevocationEvents, org/postgresql/PGConnection",
    "control/AlgorithmVersion, ru/orbita/copy/persistence/CopyIntentEntity",
    "broker/SourceExecutionFeed, jakarta/persistence/PersistenceException"
  })
  void acceptsIntendedEdgesAndExactExceptions(String source, String target) {
    assertThat(
            ArchitectureTest.violations(
                new ArchitectureTest.Bytecode("ru/orbita/" + source, Set.of(target))))
        .isEmpty();
  }

  @Test
  void readsGenericsAnnotationsArraysAndMethodBodyDependencies() throws Exception {
    try (var input =
        BadFixture.class.getResourceAsStream("ArchitectureGuardTest$BadFixture.class")) {
      assertThat(input).isNotNull();
      var dependencies = ArchitectureTest.read(input.readAllBytes()).dependencies();
      assertThat(dependencies)
          .contains(
              "jakarta/persistence/Table",
              "java/sql/Connection",
              "org/springframework/jdbc/core/JdbcTemplate",
              "java/sql/DriverManager");
    }
  }

  @jakarta.persistence.Table(name = "synthetic_only")
  static class BadFixture {
    List<java.sql.Connection> generic;
    org.springframework.jdbc.core.JdbcTemplate[] array;

    Object execute() throws Exception {
      return java.sql.DriverManager.getConnection("synthetic");
    }
  }
}
