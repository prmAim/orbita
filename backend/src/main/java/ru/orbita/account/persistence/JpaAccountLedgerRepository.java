package ru.orbita.account.persistence;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import ru.orbita.account.AccountLedgerRepository;

@Repository
public class JpaAccountLedgerRepository implements AccountLedgerRepository {
  private final EntityManager em;
  private final JdbcTemplate db;

  public JpaAccountLedgerRepository(EntityManager em, JdbcTemplate db) {
    this.em = em;
    this.db = db;
  }

  private TypedQuery<Object[]> rows(String jpql) {
    return em.createQuery(jpql, Object[].class).setFlushMode(FlushModeType.COMMIT);
  }

  private static String text(Object value) {
    return value == null ? null : value.toString();
  }

  private static BigDecimal decimal(Object value) {
    return value == null ? null : new BigDecimal(value.toString());
  }

  @Override
  public List<Receipt> receipts() {
    return rows("select e.id,e.instrumentId,e.side,e.lots,e.executedAt from MirrorTradeReceipt e")
        .getResultList()
        .stream()
        .map(
            r ->
                new Receipt(
                    (String) r[0], (String) r[1], (String) r[2], decimal(r[3]), (Instant) r[4]))
        .toList();
  }

  @Override
  public List<Fill> fills() {
    return rows(
            "select e.intentId,e.tradeId,e.price,e.lots,e.currency,e.executedAt from BrokerFillEntity e order by e.executedAt,e.id")
        .getResultList()
        .stream()
        .map(
            r ->
                new Fill(
                    text(r[0]),
                    (String) r[1],
                    (BigDecimal) r[2],
                    (BigDecimal) r[3],
                    (String) r[4],
                    (Instant) r[5]))
        .toList();
  }

  @Override
  public List<InstrumentState> states() {
    return rows("select e.instrumentId,e.reason,e.paused,e.waiting from InstrumentState e")
        .getResultList()
        .stream()
        .map(r -> new InstrumentState((String) r[0], (String) r[1], (Boolean) r[2], (Boolean) r[3]))
        .toList();
  }

  @Override
  public List<Position> positions() {
    return rows(
            "select e.instrumentId,e.copiedLots,e.manualLots,e.brokerInventoryQualified from MirrorPosition e")
        .getResultList()
        .stream()
        .map(r -> new Position((String) r[0], decimal(r[1]), decimal(r[2]), (Boolean) r[3]))
        .toList();
  }

  @Override
  public List<SourceExecution> sources() {
    return rows(
            "select e.id,e.instrumentId,e.side,e.lots,e.coefficient,e.disposition,e.executedAt from SourceExecutionEntity e order by e.executedAt,e.id")
        .getResultList()
        .stream()
        .map(
            r ->
                new SourceExecution(
                    (String) r[0],
                    (String) r[1],
                    (String) r[2],
                    (BigDecimal) r[3],
                    (BigDecimal) r[4],
                    (String) r[5],
                    (Instant) r[6]))
        .toList();
  }

  @Override
  public List<Intent> intents() {
    return rows(
            "select e.id,e.executionId,e.instrumentId,e.side,e.brokerOrderId,e.status,e.currency,e.reason,e.lots,e.requestedLots,e.executedLots,e.skippedLots,e.limitPrice,e.sentAt,e.createdAt,e.retryOf,e.cancellationPending from CopyIntent e order by e.createdAt,e.id")
        .getResultList()
        .stream()
        .map(
            r ->
                new Intent(
                    text(r[0]),
                    (String) r[1],
                    (String) r[2],
                    (String) r[3],
                    (String) r[4],
                    (String) r[5],
                    (String) r[6],
                    (String) r[7],
                    decimal(r[8]),
                    decimal(r[9]),
                    decimal(r[10]),
                    decimal(r[11]),
                    (BigDecimal) r[12],
                    (Instant) r[13],
                    (Instant) r[14],
                    text(r[15]),
                    (Boolean) r[16]))
        .toList();
  }

  @Override
  public List<SkipJournalEntry> skippedExecutions() {
    return rows(
            "select e.id,e.instrument,e.detail from JournalEntry e where e.category='SOURCE_SKIPPED' order by e.id")
        .getResultList()
        .stream()
        .map(r -> new SkipJournalEntry((Long) r[0], (String) r[1], (String) r[2]))
        .toList();
  }

  @Override
  public Optional<JournalEntry> journal(long id) {
    return rows(
            "select j.id,j.occurredAt,j.category,j.instrument,j.detail from JournalEntry j where j.id=:id")
        .setParameter("id", id)
        .getResultList()
        .stream()
        .map(
            r ->
                new JournalEntry(
                    (Long) r[0], (Instant) r[1], (String) r[2], (String) r[3], (String) r[4]))
        .findFirst();
  }

  @Override
  public Optional<String> latestJournalId(String instrument, String detail) {
    return em
        .createQuery(
            "select j.id from JournalEntry j where j.instrument=:instrument and j.detail=:detail order by j.id desc",
            Long.class)
        .setFlushMode(FlushModeType.COMMIT)
        .setParameter("instrument", instrument)
        .setParameter("detail", detail)
        .setMaxResults(1)
        .getResultList()
        .stream()
        .map(Object::toString)
        .findFirst();
  }

  @Override
  public String localRevision() {
    return db.queryForObject(
        """
   select md5(concat(
    (select coalesce(jsonb_agg(to_jsonb(t) order by id)::text,'') from copy_intent t),
    (select coalesce(jsonb_agg(to_jsonb(t) order by id)::text,'') from source_execution t),
    (select coalesce(jsonb_agg(to_jsonb(t) order by instrument_id)::text,'') from instrument_state t),
    (select coalesce(jsonb_agg(to_jsonb(t) order by instrument_id)::text,'') from mirror_position t),
    (select coalesce(jsonb_agg(to_jsonb(t) order by id)::text,'') from broker_fill t),
    (select coalesce(jsonb_agg(to_jsonb(t) order by id)::text,'') from mirror_trade_receipt t),
    (select coalesce(max(id)::text,'') from journal_entry)))
   """,
        String.class);
  }
}
