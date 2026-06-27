package com.neobank.notification.config;

import com.neobank.notification.kafka.TransactionEvent;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.serializer.JsonDeserializer;
import org.springframework.kafka.support.serializer.JsonSerializer;
import org.springframework.util.backoff.ExponentialBackOff;

import java.util.HashMap;
import java.util.Map;

/**
 * The resilience story for Kafka consumption, end to end:
 *
 * 1. A message arrives and TransactionEventListener.onTransactionEvent() throws
 *    (e.g. a transient MongoDB connection blip, or a genuinely malformed event).
 * 2. DefaultErrorHandler intercepts it and retries via ExponentialBackOff:
 *    3 attempts total, starting at 1s and doubling, capped at 10s between tries.
 * 3. If all retries are exhausted, DeadLetterPublishingRecoverer kicks in:
 *    publishes the failed message AS-IS to "txn-events.DLT" (same topic name
 *    + ".DLT" suffix by convention) and then commits the original offset,
 *    so the consumer group is NOT stuck endlessly retrying one poison message
 *    while blocking every message behind it in the partition.
 * 4. The DLT can be inspected manually, replayed after a fix, or alerted on —
 *    NOT auto-consumed by this same service, by design (avoids infinite loops
 *    if the DLT itself triggers the same failure).
 */
@Configuration
public class KafkaConsumerConfig {

    @Value("${spring.kafka.bootstrap-servers}")
    private String bootstrapServers;

    @Value("${app.kafka.topics.txn-events-dlt}")
    private String dltTopic;

    @Bean
    public ConsumerFactory<String, TransactionEvent> consumerFactory() {
        Map<String, Object> config = new HashMap<>();
        config.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        config.put(ConsumerConfig.GROUP_ID_CONFIG, "notification-service-group");
        config.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        config.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, JsonDeserializer.class);
        config.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        config.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        config.put(JsonDeserializer.TRUSTED_PACKAGES, "com.neobank.notification.kafka");
        config.put(JsonDeserializer.USE_TYPE_INFO_HEADERS, false);
        config.put(JsonDeserializer.VALUE_DEFAULT_TYPE, "com.neobank.notification.kafka.TransactionEvent");

        return new DefaultKafkaConsumerFactory<>(config);
    }

    /**
     * Separate producer factory purely for the DeadLetterPublishingRecoverer —
     * it needs a KafkaTemplate to actually publish failed messages to the DLT.
     * This is unrelated to Transaction Service's own producer; Notification
     * Service is a producer ONLY for its own dead letter topic, nothing else.
     */
    @Bean
    public ProducerFactory<String, Object> dltProducerFactory() {
        Map<String, Object> config = new HashMap<>();
        config.put(org.apache.kafka.clients.producer.ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        config.put(org.apache.kafka.clients.producer.ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        config.put(org.apache.kafka.clients.producer.ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, JsonSerializer.class);
        return new DefaultKafkaProducerFactory<>(config);
    }

    @Bean
    public KafkaTemplate<String, Object> dltKafkaTemplate() {
        return new KafkaTemplate<>(dltProducerFactory());
    }

    @Bean
    public DefaultErrorHandler errorHandler(KafkaTemplate<String, Object> dltKafkaTemplate) {
        // Publishes the failed record to "<original-topic>.DLT" after retries
        // are exhausted. Using the recoverer's (topic, partition) -> dltTopic
        // resolver explicitly rather than the default suffix behavior, to make
        // the DLT name match exactly what's configured in application.yml.
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(
                dltKafkaTemplate,
                (record, exception) -> new org.apache.kafka.common.TopicPartition(dltTopic, record.partition())
        );

        ExponentialBackOff backOff = new ExponentialBackOff(1000L, 2.0);
        backOff.setMaxInterval(10_000L);
        backOff.setMaxAttempts(3);

        DefaultErrorHandler errorHandler = new DefaultErrorHandler(recoverer, backOff);

        // Don't retry on deserialization errors (e.g. truly malformed JSON) —
        // those will never succeed no matter how many times we retry, so go
        // straight to the DLT instead of wasting 3 attempts on something
        // guaranteed to fail identically every time.
        errorHandler.addNotRetryableExceptions(
                org.springframework.kafka.support.serializer.DeserializationException.class
        );

        return errorHandler;
    }

    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, TransactionEvent> kafkaListenerContainerFactory(
            ConsumerFactory<String, TransactionEvent> consumerFactory,
            DefaultErrorHandler errorHandler
    ) {
        ConcurrentKafkaListenerContainerFactory<String, TransactionEvent> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(consumerFactory);
        factory.setCommonErrorHandler(errorHandler);

        // Manual ack mode — the listener itself calls acknowledgment.acknowledge()
        // only after successful processing (see TransactionEventListener).
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.MANUAL);

        return factory;
    }
}
