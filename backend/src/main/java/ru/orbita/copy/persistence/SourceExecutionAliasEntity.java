package ru.orbita.copy.persistence;

import jakarta.persistence.*;
import ru.orbita.copy.SourceExecutionAlias;

/** Preserves the original domain instance and maps the composite key inside persistence. */
@Entity(name = "SourceExecutionAliasEntity")
@Table(name = "source_execution_alias")
public class SourceExecutionAliasEntity {
  private final SourceExecutionAlias state;

  protected SourceExecutionAliasEntity() {
    state = new SourceExecutionAlias();
  }

  public SourceExecutionAliasEntity(SourceExecutionAlias state) {
    this.state = java.util.Objects.requireNonNull(state);
  }

  @Transient
  public SourceExecutionAlias state() {
    return state;
  }

  public static SourceExecutionAlias domain(SourceExecutionAliasEntity row) {
    return row == null ? null : row.state();
  }

  @EmbeddedId
  public SourceExecutionAliasKey getId() {
    return state.getId() == null ? null : new SourceExecutionAliasKey(state.getId());
  }

  public void setId(SourceExecutionAliasKey id) {
    state.setId(id == null ? null : id.domain());
  }

  @Column(nullable = false)
  public String getExecutionTradeId() {
    return state.getExecutionTradeId();
  }

  public void setExecutionTradeId(String value) {
    state.setExecutionTradeId(value);
  }

  @Column(nullable = false)
  public String getCanonicalTradeId() {
    return state.getCanonicalTradeId();
  }

  public void setCanonicalTradeId(String value) {
    state.setCanonicalTradeId(value);
  }

  @Column(nullable = false, length = 64)
  public String getFingerprint() {
    return state.getFingerprint();
  }

  public void setFingerprint(String value) {
    state.setFingerprint(value);
  }
}
