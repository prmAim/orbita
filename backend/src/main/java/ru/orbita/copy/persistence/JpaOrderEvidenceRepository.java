package ru.orbita.copy.persistence;

import jakarta.persistence.EntityManager;
import java.util.*;
import org.springframework.stereotype.Repository;
import ru.orbita.copy.*;
import ru.orbita.journal.JournalEntry;
import ru.orbita.journal.persistence.JournalEntryEntity;

/** Uses the caller persistence context; does not open transactions. */
@Repository
public class JpaOrderEvidenceRepository implements OrderEvidenceRepository {
  private final EntityManager em;

  public JpaOrderEvidenceRepository(EntityManager em) {
    this.em = em;
  }

  @Override
  public long highWater() {
    return em.createQuery(
            "select coalesce(max(e.id),0) from JournalEntry e where e.category='ORDER_EVIDENCE_RECEIVED'",
            Long.class)
        .getSingleResult();
  }

  @Override
  public List<JournalEntry> pending(long after, long through) {
    return em
        .createQuery(
            "from JournalEntry e where e.id>:after and e.id<=:through and e.category='ORDER_EVIDENCE_RECEIVED' and not exists (select a.id from JournalEntry a where a.category='ORDER_EVIDENCE_APPLIED' and a.detail=str(e.id)) order by e.id",
            JournalEntryEntity.class)
        .setParameter("after", after)
        .setParameter("through", through)
        .setMaxResults(200)
        .getResultList()
        .stream()
        .map(JournalEntryEntity::state)
        .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
  }

  @Override
  public List<JournalEntry> history(String account, UUID requestId) {
    return domainRows(
        em.createNativeQuery(
                """
        with receipts as materialized (
          select * from journal_entry where category='ORDER_EVIDENCE_RECEIVED'
        ), own as materialized (
          select * from receipts where detail::jsonb #>> '{evidence,accountId}'=:account
        ), direct as materialized (
          select * from own where detail::jsonb #>> '{evidence,requestId}'=:request
            or detail::jsonb #>> '{evidence,sdkEvidence,responseRequestId}'=:request
        )
        select * from own where id in (select id from direct)
          or (detail::jsonb #>> '{evidence,sdkEvidence,source}'='ORDER_STATE_STREAM'
            and exists (select 1 from direct d
              where d.detail::jsonb #>> '{evidence,sdkEvidence,source}'='ORDER_STATE_STREAM'
                and d.detail::jsonb #>> '{evidence,sdkEvidence,responseOrderId}'=own.detail::jsonb #>> '{evidence,sdkEvidence,responseOrderId}'
                and d.detail::jsonb #>> '{evidence,sdkEvidence,tradeOrderId}'=own.detail::jsonb #>> '{evidence,sdkEvidence,tradeOrderId}'))
          or (detail::jsonb #>> '{evidence,sdkEvidence,source}'='TRADES_STREAM'
            and detail::jsonb #>> '{evidence,sdkEvidence,responseOrderId}' in (
              select detail::jsonb #>> '{evidence,sdkEvidence,tradeOrderId}' from direct
              where detail::jsonb #>> '{evidence,sdkEvidence,source}'='ORDER_STATE_STREAM'))
        order by id
        """,
                JournalEntryEntity.class)
            .setParameter("account", account)
            .setParameter("request", requestId.toString())
            .getResultList());
  }

  @Override
  public boolean onlyOriginalMutation(UUID requestId) {
    return em.createQuery(
                """
        select count(c) from JournalEntry c where c.category='CANCEL_STARTED' and c.detail=:request
          and not exists (select n.id from JournalEntry n where n.category='CANCEL_KNOWN_NOT_SENT'
            and n.id>c.id and n.detail like :notSent
            and not exists (select later.id from JournalEntry later where later.category='CANCEL_STARTED'
              and later.detail=:request and later.id>c.id and later.id<n.id))
        """,
                Long.class)
            .setParameter("request", requestId.toString())
            .setParameter("notSent", requestId + ":%")
            .getSingleResult()
        == 0;
  }

  @Override
  public List<JournalEntry> latestReason(UUID requestId) {
    return domainRows(
        em.createNativeQuery(
                """
        with reasons as materialized (
          select * from journal_entry where category in ('ORDER_REASON_QUALIFIED','ORDER_REASON_INVALIDATED')
        )
        select * from reasons where detail::jsonb ->> 'requestId'=:request order by id desc limit 1
        """,
                JournalEntryEntity.class)
            .setParameter("request", requestId.toString())
            .getResultList());
  }

  @Override
  public List<JournalEntry> links(String account, String exchangeId, String internalId) {
    var query =
        em.createNativeQuery(
                """
            with links as materialized (select * from journal_entry where category='ORDER_TRADE_LINK')
            select distinct on (detail::jsonb ->> 'requestId') * from links
            where detail::jsonb ->> 'account'=:account
            and detail::jsonb ->> 'exchangeOrderId'=:orderId
            """
                    + (internalId != null
                        ? " and detail::jsonb ->> 'internalOrderId'=:internalId"
                        : "")
                    + " order by detail::jsonb ->> 'requestId',id desc limit 201",
                JournalEntryEntity.class)
            .setParameter("account", account)
            .setParameter("orderId", exchangeId);
    if (internalId != null) query.setParameter("internalId", internalId);
    var candidates = domainRows(query.getResultList());
    return candidates;
  }

  @Override
  public boolean applied(long sequence) {
    return em.createQuery(
                "select count(e) from JournalEntry e where e.category='ORDER_EVIDENCE_APPLIED' and e.detail=:sequence",
                Long.class)
            .setParameter("sequence", Long.toString(sequence))
            .getSingleResult()
        > 0;
  }

  @Override
  public void appendAndFlush(JournalEntry row) {
    em.persist(new JournalEntryEntity(row));
    em.flush();
  }

  @Override
  public void append(JournalEntry row) {
    em.persist(new JournalEntryEntity(row));
  }

  @Override
  public CopyIntent intent(UUID requestId) {
    return CopyIntentEntity.domain(em.find(CopyIntentEntity.class, requestId));
  }

  private static List<JournalEntry> domainRows(List<?> rows) {
    return rows.stream()
        .map(JournalEntryEntity.class::cast)
        .map(JournalEntryEntity::state)
        .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
  }
}
