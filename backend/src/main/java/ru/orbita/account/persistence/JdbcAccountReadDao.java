package ru.orbita.account.persistence;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import ru.orbita.account.AccountDocumentCodec;

/** PostgreSQL atomic writes, JSON predicates and advisory locking for the read model. */
@Repository
public class JdbcAccountReadDao {
  private final JdbcTemplate db;
  private final NamedParameterJdbcTemplate named;
  private final AccountDocumentCodec codec;

  public JdbcAccountReadDao(JdbcTemplate db, AccountDocumentCodec codec) {
    this.db = db;
    this.named = new NamedParameterJdbcTemplate(db);
    this.codec = codec;
  }

  public void lock(String account) {
    db.queryForObject(
        "select pg_advisory_xact_lock(hashtextextended(?,0))",
        Object.class,
        "orbita-account-read:" + account);
  }

  public void save(
      String account, String kind, String id, Object value, Instant observed, boolean current) {
    var data = codec.map(value);
    Map<String, Object> price =
        data.get("executionPrice") instanceof Map<?, ?> p ? (Map<String, Object>) p : Map.of();
    Object time =
        data.getOrDefault("time", data.getOrDefault("createdAt", data.get("lastExecutionAt")));
    var args =
        new org.springframework.jdbc.core.namedparam.MapSqlParameterSource()
            .addValue("account", account)
            .addValue("kind", kind)
            .addValue("id", id)
            .addValue("payload", codec.encode(value))
            .addValue("instrument", data.get("instrumentId"))
            .addValue("ticker", data.get("ticker"))
            .addValue("name", data.get("name"))
            .addValue("side", data.get("side"))
            .addValue("status", data.getOrDefault("status", data.get("result")))
            .addValue("origin", data.get("origin"))
            .addValue("state", data.get("state"))
            .addValue(
                "attention",
                Boolean.TRUE.equals(data.get("attention"))
                    || "PAUSED".equals(data.get("state"))
                    || "WAITING".equals(data.get("state")))
            .addValue("time", time == null ? null : Timestamp.from(Instant.parse(time.toString())))
            .addValue(
                "lots",
                decimal(
                    data.getOrDefault(
                        "lots", data.getOrDefault("brokerLots", data.get("targetLots")))))
            .addValue("executed", decimal(data.get("executedLots")))
            .addValue("price", decimal(price.get("value")))
            .addValue("current", current)
            .addValue("at", Timestamp.from(observed));
    named.update(
        """
   insert into account_read_document(account_id,kind,id,payload,instrument_id,ticker,name,side,status,origin,state,attention,event_at,lots,executed_lots,execution_price,current,observed_at)
   values(:account,:kind,:id,cast(:payload as jsonb),:instrument,:ticker,:name,:side,:status,:origin,:state,:attention,:time,:lots,:executed,:price,:current,:at)
   on conflict(account_id,kind,id) do update set payload=excluded.payload,instrument_id=excluded.instrument_id,ticker=excluded.ticker,name=excluded.name,side=excluded.side,status=excluded.status,origin=excluded.origin,state=excluded.state,attention=excluded.attention,event_at=excluded.event_at,lots=excluded.lots,executed_lots=excluded.executed_lots,execution_price=excluded.execution_price,current=excluded.current,observed_at=excluded.observed_at
   where account_read_document.payload is distinct from excluded.payload or account_read_document.current is distinct from excluded.current or account_read_document.observed_at is distinct from excluded.observed_at
   """,
        args);
  }

  private static BigDecimal decimal(Object value) {
    return value == null ? null : new BigDecimal(value.toString());
  }

  public void freshness(
      String account,
      String section,
      String status,
      Instant attempt,
      Instant success,
      Instant from,
      Instant through,
      boolean complete,
      String detail) {
    db.update(
        """
  insert into account_read_freshness values(?,?,?,?,?,?,?,?,?) on conflict(account_id,section) do update set status=excluded.status,last_attempt_at=excluded.last_attempt_at,last_success_at=coalesce(excluded.last_success_at,account_read_freshness.last_success_at),from_inclusive=excluded.from_inclusive,through_inclusive=excluded.through_inclusive,complete=excluded.complete,detail=excluded.detail
  """,
        account,
        section,
        status,
        ts(attempt),
        ts(success),
        ts(from),
        ts(through),
        complete,
        detail);
  }

  public List<Map<String, Object>> relatedOperations(String account, String kind, String id) {
    Map<String, Object> proof =
        switch (kind) {
          case "ORDER" -> Map.of("orderIds", List.of(id));
          case "FILL" -> Map.of("fills", List.of(Map.of("id", id)));
          case "JOURNAL" -> Map.of("journalId", id);
          default -> throw new IllegalArgumentException("Unsupported exact relationship");
        };
    return db.query(
        "select payload::text from account_read_document where account_id=? and kind='OPERATION' and current and payload @> cast(? as jsonb) order by id",
        (rs, n) -> codec.decode(rs.getString(1)),
        account,
        codec.encode(proof));
  }

  private static Timestamp ts(Instant value) {
    return value == null ? null : Timestamp.from(value);
  }

  private static Instant instant(Timestamp value) {
    return value == null ? null : value.toInstant();
  }

  public void saveRevision(String account, String revision) {
    db.update(
        "insert into account_read_revision values(?,?) on conflict(account_id) do update set local_revision=excluded.local_revision",
        account,
        revision);
  }

  public List<String> retainedBankOrderIds(String account) {
    var retained =
        db.query(
            "select id from account_read_document where account_id=? and kind='BANK_ORDER' and coalesce(payload->>'status','UNKNOWN') not in ('FILLED','CANCELLED','REJECTED')",
            (rs, n) -> rs.getString(1),
            account);
    return retained;
  }

  public Instant oldestCashObservation(String account) {
    var oldest =
        db.queryForObject(
            "select min(least(observed_at,(payload->>'bankAt')::timestamptz)) from account_read_document where account_id=? and kind='CASH' and payload->>'bankAt' is not null",
            Timestamp.class,
            account);
    return instant(oldest);
  }
}
