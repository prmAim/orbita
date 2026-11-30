package ru.orbita.operations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import ru.orbita.notifications.NotificationPublisher;
import ru.orbita.notifications.NotificationService;
import ru.orbita.web.OwnerCredentials;

@SpringBootTest(
    properties = {
      "orbita.telegram.enabled=false",
      "orbita.backup.enabled=false",
      "orbita.worker.enabled=false"
    })
@AutoConfigureMockMvc
@Testcontainers
class OwnerAccessIT {
  @Container
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17.11-alpine");

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry properties) {
    properties.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    properties.add("spring.datasource.username", POSTGRES::getUsername);
    properties.add("spring.datasource.password", POSTGRES::getPassword);
  }

  @Autowired MockMvc mvc;
  @Autowired OwnerCredentials credentials;
  @Autowired NotificationPublisher publisher;
  @Autowired NotificationService notifications;
  @Autowired TransactionTemplate transactions;
  @Autowired org.springframework.jdbc.core.JdbcTemplate db;

  @Autowired ru.orbita.web.OwnerCredentialRepository credentialRepository;

  @Test
  void credentialReadsStayFreshInsideOneTransactionAndUseDatabaseTransactionTime() {
    transactions.executeWithoutResult(
        tx -> {
          long before = credentialRepository.generation();
          var transactionTime =
              db.queryForObject("select current_timestamp", java.sql.Timestamp.class);
          credentialRepository.replace("synthetic-first-hash");
          assertThat(credentialRepository.generation()).isEqualTo(before + 1);
          assertThat(credentialRepository.findConfigured())
              .containsExactly(
                  new ru.orbita.web.OwnerCredentialRepository.Credential(
                      "synthetic-first-hash", before + 1));
          credentialRepository.lock();
          assertThat(credentialRepository.generation()).isEqualTo(before + 2);
          assertThat(credentialRepository.findConfigured()).isEmpty();
          assertThat(
                  db.queryForObject(
                      "select changed_at from owner_credential where singleton",
                      java.sql.Timestamp.class))
              .isEqualTo(transactionTime);
          tx.setRollbackOnly();
        });
  }

  @Test
  void concurrentCredentialChangesIncrementWithoutLosingARevocation() throws Exception {
    long before = credentials.generation();
    var ready = new java.util.concurrent.CountDownLatch(2);
    var start = new java.util.concurrent.CountDownLatch(1);
    try (var executor = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
      var futures = new java.util.ArrayList<java.util.concurrent.Future<?>>();
      for (int i = 0; i < 2; i++)
        futures.add(
            executor.submit(
                () -> {
                  ready.countDown();
                  if (!start.await(5, java.util.concurrent.TimeUnit.SECONDS))
                    throw new AssertionError("Start timeout");
                  credentials.lock();
                  return null;
                }));
      try {
        assertThat(ready.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
      } finally {
        start.countDown();
      }
      for (var future : futures) future.get(10, java.util.concurrent.TimeUnit.SECONDS);
    }
    assertThat(credentials.generation()).isEqualTo(before + 2);
  }

  @Test
  void dedicatedRevocationListenerReconnectsAndReleasesItsConnection() throws Exception {
    var datasource =
        new org.springframework.jdbc.datasource.DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    String application = "revocation-test-" + java.util.UUID.randomUUID();
    var properties = new java.util.Properties();
    properties.setProperty("ApplicationName", application);
    datasource.setConnectionProperties(properties);
    var source = new ru.orbita.web.persistence.PostgresAccessRevocationEvents(datasource);
    var generations = new java.util.concurrent.LinkedBlockingQueue<Long>();
    var disconnected = new java.util.concurrent.CountDownLatch(1);
    source.start(
        new ru.orbita.web.AccessRevocationEvents.Observer() {
          public void revoked(long generation) {
            generations.add(generation);
          }

          public void heartbeat() {}

          public void disconnected() {
            disconnected.countDown();
          }
        });
    try {
      assertThat(source.awaitReady(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
      credentials.lock();
      assertThat(generations.poll(5, java.util.concurrent.TimeUnit.SECONDS))
          .isEqualTo(credentials.generation());
      int pid =
          db.queryForObject(
              "select pid from pg_stat_activity where application_name=?",
              Integer.class,
              application);
      assertThat(db.queryForObject("select pg_terminate_backend(?)", Boolean.class, pid)).isTrue();
      assertThat(disconnected.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
      org.awaitility.Awaitility.await()
          .atMost(java.time.Duration.ofSeconds(8))
          .untilAsserted(
              () -> {
                // A NOTIFY sent before the new LISTEN has registered is intentionally not replayed.
                credentials.lock();
                assertThat(generations.poll(200, java.util.concurrent.TimeUnit.MILLISECONDS))
                    .isNotNull();
              });
    } finally {
      source.close();
    }
    org.awaitility.Awaitility.await()
        .atMost(java.time.Duration.ofSeconds(5))
        .untilAsserted(
            () ->
                assertThat(
                        db.queryForObject(
                            "select count(*) from pg_stat_activity where application_name=?",
                            Integer.class,
                            application))
                    .isZero());
  }

  @Test
  void notificationIsNotVisibleUntilOuterTransactionCommits() throws Exception {
    try (var listener =
            java.sql.DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        var statement = listener.createStatement()) {
      statement.execute("LISTEN orbita_access_changed");
      var postgres = listener.unwrap(org.postgresql.PGConnection.class);
      long before = credentials.generation();
      transactions.executeWithoutResult(
          tx -> {
            credentials.lock();
            try {
              assertThat(postgres.getNotifications(100)).isNullOrEmpty();
            } catch (java.sql.SQLException failure) {
              throw new AssertionError(failure);
            }
          });
      var events = postgres.getNotifications(2000);
      assertThat(events).hasSize(1);
      assertThat(events[0].getParameter()).isEqualTo(Long.toString(before + 1));
    }
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
  void credentialChangeAndRevocationShareCommitAndRollback(boolean lock) throws Exception {
    credentials.replace("synthetic-original-password".toCharArray());
    long generation = credentials.generation();
    String hash = credentials.loadUserByUsername("owner").getPassword();
    var login =
        mvc.perform(formLogin("/api/login").user("owner").password("synthetic-original-password"))
            .andExpect(status().isNoContent())
            .andReturn();
    var session = (MockHttpSession) login.getRequest().getSession(false);
    try (var listener =
            java.sql.DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        var statement = listener.createStatement()) {
      statement.execute("LISTEN orbita_access_changed");
      var notifications = listener.unwrap(org.postgresql.PGConnection.class);
      Runnable change =
          () -> {
            if (lock) credentials.lock();
            else credentials.replace("synthetic-replacement-password".toCharArray());
          };
      transactions.executeWithoutResult(
          tx -> {
            change.run();
            assertThat(credentials.generation()).isEqualTo(generation + 1);
            tx.setRollbackOnly();
          });
      assertThat(credentials.generation()).isEqualTo(generation);
      assertThat(credentials.loadUserByUsername("owner").getPassword()).isEqualTo(hash);
      assertThat(notifications.getNotifications(200)).isNullOrEmpty();
      mvc.perform(get("/api/status").session(session)).andExpect(status().isOk());

      change.run();
      assertThat(credentials.generation()).isEqualTo(generation + 1);
      var events = notifications.getNotifications(2000);
      assertThat(events).hasSize(1);
      assertThat(events[0].getParameter()).isEqualTo(Long.toString(generation + 1));
      mvc.perform(get("/api/status").session(session)).andExpect(status().isUnauthorized());
      mvc.perform(formLogin("/api/login").user("owner").password("synthetic-original-password"))
          .andExpect(status().isUnauthorized());
      if (!lock)
        mvc.perform(
                formLogin("/api/login").user("owner").password("synthetic-replacement-password"))
            .andExpect(status().isNoContent());
    }
  }

  @Test
  void anonymousAccountDataAndUnknownAssetsStayProtectedWithoutFrontendResources()
      throws Exception {
    assertThat(getClass().getResource("/static/index.html")).isNull();
    assertThat(getClass().getResource("/static/app.js")).isNull();
    mvc.perform(get("/api/csrf"))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"));
    mvc.perform(get("/unknown-module.js")).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/account/assets")).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/account/orders")).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/account/operations")).andExpect(status().isUnauthorized());
  }

  @Test
  void positionHttpContractPreservesInventoryQualificationAndExactRatioStrings() throws Exception {
    credentials.replace("synthetic-only-passphrase".toCharArray());
    var login =
        mvc.perform(formLogin("/api/login").user("owner").password("synthetic-only-passphrase"))
            .andExpect(status().isNoContent())
            .andReturn();
    var session = (MockHttpSession) login.getRequest().getSession(false);
    db.update(
        "insert into mirror_position(instrument_id,copied_lots,manual_lots,broker_lots,broker_inventory_qualified) values('coverage-stock',2,1,3,true) on conflict(instrument_id) do update set broker_inventory_qualified=true");
    db.update(
        "update control_state set coefficient=1::numeric/3,ratio_numerator=1,ratio_denominator=3 where id=1");
    mvc.perform(get("/api/positions").session(session))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath(
                "$[?(@.instrumentId=='coverage-stock')].brokerInventoryQualified",
                org.hamcrest.Matchers.hasItem(true)))
        .andExpect(
            jsonPath(
                "$[?(@.instrumentId=='coverage-stock')].brokerLots",
                org.hamcrest.Matchers.hasItem("3")));
    mvc.perform(get("/api/status").session(session))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.ratioNumerator").value("1"))
        .andExpect(jsonPath("$.ratioDenominator").value("3"))
        .andExpect(jsonPath("$.coefficient").isString());
  }

  @Test
  void ownerJournalAndNotificationExposeTheSameAuthoritativeText() throws Exception {
    credentials.replace("synthetic-only-passphrase".toCharArray());
    var login =
        mvc.perform(formLogin("/api/login").user("owner").password("synthetic-only-passphrase"))
            .andExpect(status().isNoContent())
            .andReturn();
    var session = (MockHttpSession) login.getRequest().getSession(false);
    var id =
        transactions.execute(
            status ->
                publisher.publish(
                    "SKIP",
                    "SBER",
                    java.time.Instant.parse("2026-11-13T09:00:00Z"),
                    "Покупка SBER. Недостаточно собственных рублей."));
    String text = notifications.get(id).text();
    mvc.perform(get("/api/journal").session(session))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[*].detail", org.hamcrest.Matchers.hasItem(text)));
  }

  @Test
  void resetImmediatelyRevokesExistingSessionAndSignalsOpenPageBeforeNewPassword()
      throws Exception {
    credentials.replace("synthetic-only-passphrase".toCharArray());
    mvc.perform(get("/api/journal")).andExpect(status().isUnauthorized());
    var login =
        mvc.perform(formLogin("/api/login").user("owner").password("synthetic-only-passphrase"))
            .andExpect(status().isNoContent())
            .andReturn();
    var session = (MockHttpSession) login.getRequest().getSession(false);
    mvc.perform(get("/api/journal").session(session))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"));
    mvc.perform(post("/api/control/stop").session(session)).andExpect(status().isForbidden());
    var stream =
        mvc.perform(get("/api/access-events").session(session))
            .andExpect(request().asyncStarted())
            .andReturn();
    credentials.lock();
    org.awaitility.Awaitility.await()
        .atMost(java.time.Duration.ofSeconds(5))
        .untilAsserted(
            () -> assertThat(stream.getResponse().getContentAsString()).contains("access-revoked"));
    mvc.perform(get("/api/journal").session(session)).andExpect(status().isUnauthorized());
    mvc.perform(formLogin("/api/login").user("owner").password("synthetic-only-passphrase"))
        .andExpect(status().isUnauthorized());
    credentials.replace("new-synthetic-passphrase".toCharArray());
    mvc.perform(formLogin("/api/login").user("owner").password("new-synthetic-passphrase"))
        .andExpect(status().isNoContent());
  }

  @Test
  void authenticatedSessionSurvivesPageReadsAndExplicitLogoutRevokesIt() throws Exception {
    credentials.replace("synthetic-only-passphrase".toCharArray());
    var login =
        mvc.perform(formLogin("/api/login").user("owner").password("synthetic-only-passphrase"))
            .andExpect(status().isNoContent())
            .andReturn();
    var session = (MockHttpSession) login.getRequest().getSession(false);
    mvc.perform(get("/api/status").session(session)).andExpect(status().isOk());
    mvc.perform(get("/api/journal").session(session)).andExpect(status().isOk());
    mvc.perform(get("/api/status").session(session)).andExpect(status().isOk());
    mvc.perform(post("/api/logout").session(session).with(csrf()))
        .andExpect(status().isNoContent());
    mvc.perform(get("/api/journal").session(session)).andExpect(status().isUnauthorized());
  }
}
