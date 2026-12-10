package dev.bpmcrafters.example.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.gruelbox.transactionoutbox.DefaultPersistor;
import com.gruelbox.transactionoutbox.Dialect;
import com.gruelbox.transactionoutbox.InvocationSerializer;
import com.gruelbox.transactionoutbox.TransactionOutbox;
import com.gruelbox.transactionoutbox.jackson.JacksonInvocationSerializer;
import com.gruelbox.transactionoutbox.spring.SpringInstantiator;
import com.gruelbox.transactionoutbox.spring.SpringTransactionManager;
import java.util.concurrent.TimeUnit;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration
@Import({SpringTransactionManager.class, SpringInstantiator.class})
public class OutboxConfiguration {

  @Bean
  public InvocationSerializer invocationSerializer() {
    return JacksonInvocationSerializer.builder().mapper(new ObjectMapper()).build();
  }

  @Bean
  public TransactionOutbox transactionOutbox(
    SpringTransactionManager transactionManager,
    SpringInstantiator instantiator,
    InvocationSerializer invocationSerializer
  ) {
    return TransactionOutbox.builder()
      .transactionManager(transactionManager)
      .instantiator(instantiator)
      .persistor(DefaultPersistor.builder().dialect(Dialect.H2).serializer(invocationSerializer).build())
      .build();
  }

  @Bean
  public OutboxFlush outboxFlush(TransactionOutbox transactionOutbox) {
    return new OutboxFlush(transactionOutbox);
  }

  public record OutboxFlush(TransactionOutbox transactionOutbox) {

    @Scheduled(fixedDelay = 10, timeUnit = TimeUnit.SECONDS)
    public void flush() {
      transactionOutbox.flush();
    }
  }
}
