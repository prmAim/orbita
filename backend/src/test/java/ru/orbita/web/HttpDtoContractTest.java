package ru.orbita.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import ru.orbita.account.*;
import ru.orbita.control.ControlService;
import ru.orbita.copy.*;
import ru.orbita.journal.JournalEntry;
import ru.orbita.notifications.NotificationService;
import ru.orbita.operations.*;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Frozen wire examples recorded before replacing service return types with HTTP DTOs. */
class HttpDtoContractTest {
  private final JsonMapper json = JsonMapper.builder().build();
  private final JsonNode fixtures =
      json.readTree(getClass().getResourceAsStream("/contracts/http-dto.json"));
  private final AccountReadService reads = mock(AccountReadService.class);
  private final ControlService control = mock(ControlService.class);
  private final CopyService copies = mock(CopyService.class);
  private final AcceptanceService acceptance = mock(AcceptanceService.class);
  private final NotificationService notifications = mock(NotificationService.class);
  private final MigrationService migration = mock(MigrationService.class);
  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(
              new AccountReadController(
                      reads, new ru.orbita.account.api.AccountResponseMapper(json)),
                  new ControlController(control, acceptance, copies),
              new OperationsController(notifications, mock(BackupService.class)),
                  new MigrationController(migration))
          .setControllerAdvice(new ApiErrors())
          .build();

  private Map<String, Object> fields(String name) {
    return json.convertValue(
        fixtures.get(name), new TypeReference<LinkedHashMap<String, Object>>() {});
  }

  private <T> T fixture(String name, Class<T> type) {
    return json.treeToValue(fixtures.get(name), type);
  }

  private void response(String path, Object expected) throws Exception {
    var body =
        mvc.perform(get(path))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(json.readTree(body)).isEqualTo(json.readTree(json.writeValueAsString(expected)));
  }

  @ParameterizedTest
  @ValueSource(strings = {"assets", "orders", "operations"})
  void collectionWireShapeIncludesNullsAndExactDecimalStrings(String section) throws Exception {
    String item =
        Map.of("assets", "asset", "orders", "order", "operations", "operation").get(section);
    var cash = section.equals("assets") ? List.of(fields("cash")) : List.<Map<String, Object>>of();
    when(reads.page(eq(section), any()))
        .thenReturn(
            new AccountReadService.Page(
                List.of(fields(item)), 123, 2, 50, "instrument", "asc", fields("freshness"), cash));
    var expected = new LinkedHashMap<String, Object>();
    expected.put("items", List.of(fixtures.get(item)));
    expected.put("total", 123);
    expected.put("page", 2);
    expected.put("size", 50);
    expected.put("sort", "instrument");
    expected.put("direction", "asc");
    expected.put("freshness", fixtures.get("freshness"));
    expected.put("cash", cash);
    response("/api/account/" + section + "?page=2&size=50&sort=instrument&direction=asc", expected);
    verify(reads)
        .page(
            section,
            AccountQuery.parse(
                Map.of("page", "2", "size", "50", "sort", "instrument", "direction", "asc")));
  }

  @ParameterizedTest
  @ValueSource(strings = {"order", "operation", "fill"})
  void exactLookupPreservesOpaqueIdsAndOnlyExactOrderAndFillAddMembership(String kind)
      throws Exception {
    var row = fields(kind);
    if (!kind.equals("operation")) row.put("operationIds", List.of("source:1"));
    String id = "opaque/идентификатор+=?";
    when(reads.exact(kind.toUpperCase(Locale.ROOT), id)).thenReturn(row);
    var body =
        mvc.perform(get("/api/account/" + kind).param("id", id))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(json.readTree(body)).isEqualTo(json.valueToTree(row));
  }

  @Test
  void exactJournalRetainsNumericIdAndEmptyAssociations() throws Exception {
    var row = fields("journal");
    row.put("operationIds", List.of());
    row.put("orderIds", List.of());
    row.put("fillIds", List.of());
    when(reads.journal(42)).thenReturn(row);
    response("/api/account/journal?id=42", row);
  }

  @Test
  void serviceRecordsHaveStableHttpShapes() throws Exception {
    when(control.instruments())
        .thenReturn(List.of(fixture("instrument", ControlService.InstrumentStatus.class)));
    when(copies.journal(0, 100)).thenReturn(List.of(fixture("journal", JournalEntry.View.class)));
    when(acceptance.checks()).thenReturn(List.of(fixture("shadow", ShadowCheck.View.class)));
    when(notifications.list(100))
        .thenReturn(List.of(fixture("notification", NotificationService.View.class)));
    UUID id = UUID.fromString(fixtures.get("notification").get("id").asString());
    when(notifications.attempts(id))
        .thenReturn(List.of(fixture("attempt", NotificationService.Attempt.class)));
    response("/api/instruments", List.of(fixtures.get("instrument")));
    response("/api/journal", List.of(fixtures.get("journal")));
    response("/api/acceptance/checks", List.of(fixtures.get("shadow")));
    response("/api/notifications", List.of(fixtures.get("notification")));
    response("/api/notifications/" + id + "/attempts", List.of(fixtures.get("attempt")));
    when(notifications.retryNow(id))
        .thenReturn(fixture("notification", NotificationService.View.class));
    var body =
        mvc.perform(post("/api/notifications/" + id + "/retry"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(json.readTree(body)).isEqualTo(fixtures.get("notification"));
  }

  @Test
  void controlRequestsAndDecimalResponsesKeepTheirContracts() throws Exception {
    var amount = new java.math.BigDecimal("9007199254740993.1234567890");
    var state =
        new ControlService.Status(
            "STOPPED",
            new java.math.BigDecimal("1.2500"),
            null,
            null,
            amount,
            null,
            false,
            false,
            true,
            null,
            new java.math.BigInteger("9007199254740993"),
            java.math.BigInteger.TEN,
            0);
    when(control.status()).thenReturn(state);
    when(control.issuePermit(amount)).thenReturn(state);
    var expected =
        json.readTree(
            """
        {"mode":"STOPPED","coefficient":"1.25","observationBoundary":null,
         "automaticBoundary":null,"permitLimit":"9007199254740993.123456789",
         "permitIssuedAt":null,"recalculationRunning":false,"recalculationPaused":false,
         "reconciled":true,"lastError":null,"ratioNumerator":"9007199254740993",
         "ratioDenominator":"10","failedAttempts":0}
        """);
    response("/api/status", expected);
    var result =
        mvc.perform(
                post("/api/control/permit")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"rubLimit\":\"9007199254740993.1234567890\"}"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(json.readTree(result)).isEqualTo(expected);
    verify(control).issuePermit(amount);
    mvc.perform(
            post("/api/instruments/id/pause")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"  Причина паузы  \"}"))
        .andExpect(status().isOk());
    verify(control).pauseInstrument("id", "  Причина паузы  ");
    when(copies.positions())
        .thenReturn(
            List.of(new MirrorPosition.View("id", 9007199254740993L, 0, amount, null, false)));
    response(
        "/api/positions",
        json.readTree(
            """
        [{"instrumentId":"id","copiedLots":9007199254740993,"manualLots":0,
          "brokerLots":"9007199254740993.123456789","brokerReadAt":null,
          "brokerInventoryQualified":false}]
        """));
  }

  @Test
  void infrastructureResponsesRetainFrameworkAndCollectorWireShapes() {
    var csrf =
        new org.springframework.security.web.csrf.DefaultCsrfToken(
            "X-CSRF-TOKEN", "_csrf", "synthetic-token");
    assertThat(json.<JsonNode>valueToTree(ru.orbita.web.dto.CsrfResponse.from(csrf)))
        .isEqualTo(json.valueToTree(csrf));
    var clock =
        new ru.orbita.time.QualifiedClockEvidenceFile.Context(
            UUID.randomUUID(),
            "host",
            "collector",
            java.time.Instant.parse("2026-11-28T00:00:00Z"),
            9007199254740993L);
    assertThat(json.<JsonNode>valueToTree(ru.orbita.time.api.dto.ClockContextResponse.from(clock)))
        .isEqualTo(json.valueToTree(clock));
    var scope =
        new ru.orbita.valuation.QualifiedRateProvider.Scope(
            "account",
            "instrument",
            "USD",
            ru.orbita.valuation.QualifiedRateProvider.Purpose.PRE_SEND);
    var rate =
        new ru.orbita.valuation.QualifiedRateFileProvider.Context(
            UUID.randomUUID(), "collector", scope, "rate.json");
    assertThat(
            json.<JsonNode>valueToTree(
                ru.orbita.valuation.api.dto.ValuationContextResponse.from(rate)))
        .isEqualTo(json.valueToTree(rate));
  }

  @Test
  void emptyPageAndOptionalFreshnessSectionsArePreserved() throws Exception {
    var freshness = fields("freshness");
    freshness.put("executions", freshness.get("orders"));
    var page =
        new AccountReadService.Page(List.of(), 0, 0, 25, "time", "desc", freshness, List.of());
    when(reads.page(eq("assets"), any())).thenReturn(page);
    response("/api/account/assets", page);
    verify(reads).page("assets", AccountQuery.defaults());
  }

  @Test
  void migrationRoundTripKeepsRequestAndResponseFields() throws Exception {
    var manifest = fixture("manifest", MigrationService.Manifest.class);
    var verification = fixture("verification", MigrationService.Verification.class);
    when(migration.exportManifest("source/1")).thenReturn(manifest);
    when(migration.compare(manifest)).thenReturn(verification);
    when(migration.verifications()).thenReturn(List.of(verification));
    var exported =
        mvc.perform(
                post("/api/migration/manifest")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"executionId\":\"source/1\"}"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(json.readTree(exported)).isEqualTo(fixtures.get("manifest"));
    var verified =
        mvc.perform(
                post("/api/migration/verify")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(exported))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(json.readTree(verified)).isEqualTo(fixtures.get("verification"));
    verify(migration).compare(manifest);
    response("/api/migration/verifications", List.of(fixtures.get("verification")));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "unknown=1",
        "attention=yes",
        "page=-1",
        "size=10",
        "from=invalid",
        "side=HOLD",
        "direction=sideways"
      })
  void invalidQueriesKeep400AndDoNotReachService(String query) throws Exception {
    mvc.perform(get("/api/account/assets?" + query)).andExpect(status().isBadRequest());
    verifyNoInteractions(reads);
  }

  @Test
  void validationAndMissingEntriesKeepTheirHttpStatuses() throws Exception {
    mvc.perform(
            post("/api/control/permit")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"rubLimit\":0}"))
        .andExpect(status().isBadRequest());
    mvc.perform(
            post("/api/instruments/id/pause")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\" \"}"))
        .andExpect(status().isBadRequest());
    mvc.perform(
            post("/api/migration/manifest")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"executionId\":\"\"}"))
        .andExpect(status().isBadRequest());
    when(reads.exact("ORDER", "missing")).thenThrow(new NoSuchElementException());
    mvc.perform(get("/api/account/order?id=missing")).andExpect(status().isNotFound());
    verifyNoInteractions(control, migration);
  }
}
