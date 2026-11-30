package ru.orbita.account.api.dto;

import java.util.Map;
import ru.orbita.account.AccountQuery;

public record AccountPageRequest(
    String q,
    String instrumentId,
    String side,
    String status,
    String origin,
    String state,
    Boolean attention,
    java.time.Instant from,
    java.time.Instant to,
    String sort,
    String direction,
    int page,
    int size) {
  /** Retain the existing strict parameter whitelist, defaults and validation. */
  public static AccountPageRequest parse(Map<String, String> parameters) {
    var query = AccountQuery.parse(parameters);
    return new AccountPageRequest(
        query.q(),
        query.instrumentId(),
        query.side(),
        query.status(),
        query.origin(),
        query.state(),
        query.attention(),
        query.from(),
        query.to(),
        query.sort(),
        query.direction(),
        query.page(),
        query.size());
  }

  public AccountQuery toQuery() {
    return new AccountQuery(
        q,
        instrumentId,
        side,
        status,
        origin,
        state,
        attention,
        from,
        to,
        sort,
        direction,
        page,
        size);
  }
}
