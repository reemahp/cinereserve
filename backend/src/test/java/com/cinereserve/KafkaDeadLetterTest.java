package com.cinereserve;

import static org.assertj.core.api.Assertions.assertThat;

import com.cinereserve.events.BookingConfirmedEvent;
import com.cinereserve.events.OutboxEvent;
import com.cinereserve.events.OutboxRepository;
import java.time.Duration;
import java.util.Map;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;

/**
 * Real Kafka (an embedded broker in this JVM, no Docker):
 *  - an outbox row is relayed to the topic
 *  - a message the consumer cannot process is retried and then lands on booking.confirmed.DLT
 */
@SpringBootTest(properties = {
        "cinereserve.seed.enabled=false",
        "cinereserve.kafka.enabled=true",
        "cinereserve.kafka.retry-interval-ms=100",
        "cinereserve.kafka.retries=2",
        "cinereserve.outbox.poll-ms=200",
        "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}",
        "spring.kafka.consumer.auto-offset-reset=earliest",
        "spring.kafka.consumer.group-id=notification-service",
        "spring.kafka.producer.acks=all"})
@EmbeddedKafka(partitions = 3, topics = {"booking.confirmed", "booking.confirmed.DLT"})
class KafkaDeadLetterTest {

    @Autowired EmbeddedKafkaBroker broker;
    @Autowired KafkaTemplate<String, String> kafkaTemplate;
    @Autowired OutboxRepository outboxRepository;

    @Test
    void outboxRowIsRelayedToKafka() throws Exception {
        String payload = "{\"bookingId\":424242,\"reference\":\"CRTEST0001\",\"userEmail\":\"a@b.c\",\"seats\":[\"A1\"]}";
        OutboxEvent saved = outboxRepository.save(new OutboxEvent(BookingConfirmedEvent.TOPIC, "424242", payload));

        try (Consumer<String, String> consumer = testConsumer("outbox-check")) {
            broker.consumeFromAnEmbeddedTopic(consumer, BookingConfirmedEvent.TOPIC);
            ConsumerRecord<String, String> record = KafkaTestUtils.getSingleRecord(consumer,
                    BookingConfirmedEvent.TOPIC, Duration.ofSeconds(20));
            assertThat(record.key()).isEqualTo("424242");
            assertThat(record.value()).isEqualTo(payload);
        }
        // and the row is marked as sent
        for (int i = 0; i < 50 && outboxRepository.findById(saved.getId()).orElseThrow().getPublishedAt() == null; i++) {
            Thread.sleep(100);
        }
        assertThat(outboxRepository.findById(saved.getId()).orElseThrow().getPublishedAt()).isNotNull();
    }

    @Test
    void poisonMessage_endsUpOnTheDeadLetterTopic() throws Exception {
        kafkaTemplate.send(BookingConfirmedEvent.TOPIC, "bad", "this is not json").get();

        try (Consumer<String, String> consumer = testConsumer("dlt-check")) {
            broker.consumeFromAnEmbeddedTopic(consumer, BookingConfirmedEvent.TOPIC + ".DLT");
            ConsumerRecord<String, String> dead = KafkaTestUtils.getSingleRecord(consumer,
                    BookingConfirmedEvent.TOPIC + ".DLT", Duration.ofSeconds(30));
            assertThat(dead.value()).isEqualTo("this is not json");
            assertThat(dead.headers().lastHeader("kafka_dlt-exception-message")).isNotNull();
        }
    }

    private Consumer<String, String> testConsumer(String group) {
        Map<String, Object> props = KafkaTestUtils.consumerProps(group + System.nanoTime(), "false", broker);
        props.put("auto.offset.reset", "earliest");
        return new DefaultKafkaConsumerFactory<>(props, new StringDeserializer(), new StringDeserializer())
                .createConsumer();
    }
}
