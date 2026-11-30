package ru.orbita.account;

import java.time.Instant;
import java.util.*;

/** Read-model persistence port. The application owns transactions and account locking order. */
public interface AccountReadRepository {
  record Document(String id, Map<String, Object> data, Instant observedAt, boolean current) {}

  record Result(List<Map<String, Object>> items, long total) {}

  void lock(String account);

  List<Document> documents(String account, String kind);

  void hide(String account, String kind);

  void hide(String account, String kind, String id);

  void save(
      String account, String kind, String id, Object value, Instant observed, boolean current);

  void freshness(
      String account,
      String section,
      String status,
      Instant attempt,
      Instant success,
      Instant from,
      Instant through,
      boolean complete,
      String detail);

  Map<String, Object> freshness(String account, Instant now);

  Result page(String account, String kind, AccountQuery query);

  Map<String, Object> exact(String account, String kind, String id);

  List<Map<String, Object>> relatedOperations(String account, String kind, String id);

  List<String> retainedOrderIds(String account);

  List<String> savedAccounts();

  Optional<String> revision(String account);

  void saveRevision(String account, String revision);
}
