package com.neobank.audit;

import com.neobank.audit.kafka.TransactionEvent;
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
 * Same rationale as Notification Service's TestKafkaProducerConfig — Audit
 * Service has no production KafkaTemplate<String, TransactionEvent> bean of
 * its own (it's a pure consumer), so this test-only config provides one to
 * simulate Transaction Service publishing into the embedded broker.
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
