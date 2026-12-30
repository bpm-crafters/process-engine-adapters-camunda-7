package dev.bpmcrafters.example.outbox;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("outbox-demo")
public record OutboxDemoProperties(boolean failFirstSend, boolean failAfterOutboxWrite) {
}
