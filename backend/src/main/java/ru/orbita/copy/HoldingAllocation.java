package ru.orbita.copy;

/** Domain state without ORM dependencies; repository-owned instances stay in their transaction. */
public class HoldingAllocation {
  String sourceExecutionId;
  String instrumentId;
  long lots;

  public String getSourceExecutionId() {
    return sourceExecutionId;
  }

  public void setSourceExecutionId(String value) {
    sourceExecutionId = value;
  }

  public String getInstrumentId() {
    return instrumentId;
  }

  public void setInstrumentId(String value) {
    instrumentId = value;
  }

  public long getLots() {
    return lots;
  }

  public void setLots(long value) {
    lots = value;
  }

  public HoldingAllocation() {}

  HoldingAllocation(String source, String instrument, long quantity) {
    sourceExecutionId = source;
    instrumentId = instrument;
    lots = quantity;
  }

  public record View(String sourceExecutionId, String instrumentId, long lots) {}

  public View view() {
    return new View(sourceExecutionId, instrumentId, lots);
  }
}
