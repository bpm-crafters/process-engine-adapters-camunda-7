package dev.bpmcrafters.example.outbox;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("outbox-demo")
public class OutboxDemoProperties {

  private boolean failFirstSend;
  private boolean failAfterOutboxWrite;

  public boolean isFailFirstSend() {
    return failFirstSend;
  }

  public void setFailFirstSend(boolean failFirstSend) {
    this.failFirstSend = failFirstSend;
  }

  public boolean isFailAfterOutboxWrite() {
    return failAfterOutboxWrite;
  }

  public void setFailAfterOutboxWrite(boolean failAfterOutboxWrite) {
    this.failAfterOutboxWrite = failAfterOutboxWrite;
  }
}
