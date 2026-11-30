package ru.orbita.account.persistence;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Repository;
import ru.orbita.account.*;

@Repository
public class JpaAccountReadRepository implements AccountReadRepository {
  private final EntityManager em;
  private final JdbcAccountReadDao sql;
  private final AccountDocumentCodec codec;

  public JpaAccountReadRepository(
      EntityManager em, JdbcAccountReadDao sql, AccountDocumentCodec codec) {
    this.em = em;
    this.sql = sql;
    this.codec = codec;
  }

  private <T> TypedQuery<T> query(String jpql, Class<T> type) {
    return em.createQuery(jpql, type).setFlushMode(FlushModeType.COMMIT);
  }

  @Override
  public void lock(String account) {
    sql.lock(account);
  }

  @Override
  public void save(
      String account, String kind, String id, Object value, Instant observed, boolean current) {
    sql.save(account, kind, id, value, observed, current);
  }

  @Override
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
    sql.freshness(account, section, status, attempt, success, from, through, complete, detail);
  }

  @Override
  public List<Map<String, Object>> relatedOperations(String account, String kind, String id) {
    return sql.relatedOperations(account, kind, id);
  }

  @Override
  public void saveRevision(String account, String revision) {
    sql.saveRevision(account, revision);
  }

  @Override
  public List<Document> documents(String account, String kind) {
    return query(
            "select d.id,d.payload,d.observedAt,d.current from AccountReadDocument d where d.accountId=:account and d.kind=:kind order by d.id",
            Object[].class)
        .setParameter("account", account)
        .setParameter("kind", kind)
        .getResultList()
        .stream()
        .map(
            r ->
                new Document(
                    (String) r[0], codec.decode((String) r[1]), (Instant) r[2], (Boolean) r[3]))
        .toList();
  }

  @Override
  public void hide(String account, String kind) {
    hideQuery().setParameter("account", account).setParameter("kind", kind).executeUpdate();
  }

  private Query hideQuery() {
    return em.createQuery(
            "update AccountReadDocument d set d.current=false where d.accountId=:account and d.kind=:kind and d.current=true")
        .setFlushMode(FlushModeType.COMMIT);
  }

  @Override
  public void hide(String account, String kind, String id) {
    em.createQuery(
            "update AccountReadDocument d set d.current=false where d.accountId=:account and d.kind=:kind and d.id=:id and d.current=true")
        .setFlushMode(FlushModeType.COMMIT)
        .setParameter("account", account)
        .setParameter("kind", kind)
        .setParameter("id", id)
        .executeUpdate();
  }

  @Override
  public Map<String, Object> exact(String account, String kind, String id) {
    if (id == null || id.isBlank() || id.length() > 8000)
      throw new IllegalArgumentException("Invalid exact ID");
    return query(
            "select d.payload from AccountReadDocument d where d.accountId=:account and d.kind=:kind and d.id=:id",
            String.class)
        .setParameter("account", account)
        .setParameter("kind", kind)
        .setParameter("id", id)
        .getResultList()
        .stream()
        .map(codec::decode)
        .findFirst()
        .orElseThrow(NoSuchElementException::new);
  }

  @Override
  public Optional<String> revision(String account) {
    return query(
            "select r.localRevision from AccountReadRevision r where r.accountId=:account",
            String.class)
        .setParameter("account", account)
        .getResultList()
        .stream()
        .findFirst();
  }

  @Override
  public List<String> retainedOrderIds(String account) {
    var retained = sql.retainedBankOrderIds(account);
    retained.addAll(
        query(
                "select c.brokerOrderId from CopyIntent c where c.brokerOrderId is not null and c.status in ('SEND_STARTED','ACTIVE','UNKNOWN','CANCEL_STARTED')",
                String.class)
            .getResultList());
    return retained;
  }

  @Override
  public List<String> savedAccounts() {
    return query(
            "select d.accountId as account from AccountReadDocument d where d.accountId<>'unconfigured' union select f.accountId as account from AccountReadFreshness f where f.accountId<>'unconfigured' order by account",
            String.class)
        .getResultList();
  }

  @Override
  public Result page(String account, String kind, AccountQuery q) {
    var params = new HashMap<String, Object>();
    params.put("account", account);
    params.put("kind", kind);
    StringBuilder where =
        new StringBuilder("d.accountId=:account and d.kind=:kind and d.current=true");
    for (var filter :
        List.of(
            new String[] {"instrumentId", q.instrumentId()},
            new String[] {"side", q.side()},
            new String[] {"status", q.status()},
            new String[] {"origin", q.origin()},
            new String[] {"state", q.state()}))
      if (filter[1] != null) {
        where.append(" and ").append(filter[0]).append("=:").append(filter[0]);
        params.put(filter[0], filter[1]);
      }
    if (q.q() != null && !q.q().isBlank()) {
      where.append(
          " and (locate(lower(:search),lower(coalesce(d.ticker,'')))>0 or locate(lower(:search),lower(coalesce(d.name,'')))>0)");
      params.put("search", q.q());
    }
    if (q.attention() != null) {
      where.append(" and attention=:attention");
      params.put("attention", q.attention());
    }
    if (q.from() != null) {
      where.append(" and eventAt>=:from");
      params.put("from", q.from());
    }
    if (q.to() != null) {
      where.append(" and eventAt<=:to");
      params.put("to", q.to());
    }
    String sort =
        Map.of(
                "time",
                "eventAt",
                "instrument",
                "coalesce(ticker,instrumentId)",
                "side",
                "side",
                "status",
                "status",
                "origin",
                "origin",
                "lots",
                "lots",
                "executedLots",
                "executedLots",
                "executionPrice",
                "executionPrice")
            .get(q.sort());
    var countQuery = query("select count(d) from AccountReadDocument d where " + where, Long.class);
    params.forEach(countQuery::setParameter);
    long count = countQuery.getSingleResult();
    var pageQuery =
        query(
            "select d.payload from AccountReadDocument d where "
                + where
                + " order by "
                + sort
                + " "
                + q.direction()
                + " nulls last,d.id asc",
            String.class);
    params.forEach(pageQuery::setParameter);
    var rows =
        pageQuery
            .setFirstResult(Math.multiplyExact(q.page(), q.size()))
            .setMaxResults(q.size())
            .getResultList()
            .stream()
            .map(codec::decode)
            .toList();
    return new Result(rows, count);
  }

  @Override
  public Map<String, Object> freshness(String account, Instant now) {
    var out = new LinkedHashMap<String, Object>();
    for (String section : List.of("assets", "orders", "history", "cash"))
      out.put(
          section,
          AccountDocumentCodec.fields(
              "status",
              "NEVER",
              "lastAttemptAt",
              null,
              "lastSuccessAt",
              null,
              "from",
              null,
              "through",
              null,
              "complete",
              false,
              "detail",
              "No broker observation"));
    for (var row :
        query(
                "select f.section,f.status,f.lastAttemptAt,f.lastSuccessAt,f.fromInclusive,f.throughInclusive,f.complete,f.detail from AccountReadFreshness f where f.accountId=:account",
                Object[].class)
            .setParameter("account", account)
            .getResultList()) {
      String section = (String) row[0];
      String status = (String) row[1];
      Instant attempted = (Instant) row[2], success = (Instant) row[3];
      Instant freshAt = section.equals("cash") && success != null ? success : attempted;
      if (freshAt != null && freshAt.plusSeconds(30).isBefore(now)) status = "STALE";
      out.put(
          section,
          AccountDocumentCodec.fields(
              "status",
              status,
              "lastAttemptAt",
              attempted,
              "lastSuccessAt",
              success,
              "from",
              row[4],
              "through",
              row[5],
              "complete",
              row[6],
              "detail",
              row[7]));
    }
    var oldest = sql.oldestCashObservation(account);
    if (oldest != null && oldest.plusSeconds(30).isBefore(now))
      ((Map<String, Object>) out.get("cash")).put("status", "STALE");
    return out;
  }
}
