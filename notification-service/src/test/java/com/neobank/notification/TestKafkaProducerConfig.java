package com.neobank.notification;

import com.neobank.notification.kafka.TransactionEvent;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.support.serializer.JsonSerializer;
import org.springframework.kafka.test.EmbeddedKafkaBroker;

import java.util.HashMap;
import java.util.Map;

/**
 * Notification Service has no production KafkaTemplate<String, TransactionEvent>
 * bean of its own (it's a consumer, not a producer, of this event type) — this
 * test-only config provides one purely so the integration test can publish a
 * test message into the embedded broker, simulating what Transaction Service
 * would really do in production.
 */
@TestConfiguration
public class TestKafkaProducerConfig {

    @Bean
    @Primary
    public ProducerFactory<String, TransactionEvent> testProducerFactory(EmbeddedKafkaBroker broker) {
        Map<String, Object> config = new HashMap<>();
        config.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, broker.getBrokersAsString());
        config.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        config.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, JsonSerializer.class);
        return new DefaultKafkaProducerFactory<>(config);
    }

    @Bean
    @Primary
    public KafkaTemplate<String, TransactionEvent> testKafkaTemplate(ProducerFactory<String, TransactionEvent> testProducerFactory) {
        return new KafkaTemplate<>(testProducerFactory);
    }
}
