package dev.ledger.outbox;

import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

@Component
public class OutboxJob {

    private final OutboxRepository events;
    private final KafkaTemplate<String, String> kafka;


    public OutboxJob(OutboxRepository events, KafkaTemplate<String, String> kafka) {
        this.events = events;
        this.kafka = kafka;
    }

    @Scheduled(fixedDelay = 100)
    @Transactional
    public void sendEvents() throws Exception{
        List<OutboxEvent> batch = events.findUnsent();
        if (batch.isEmpty()) {
            return;
        }

        List<CompletableFuture<?>> sends = new ArrayList<>();
        for (OutboxEvent event : batch) {
            sends.add(kafka.send("transfers", event.transferId().toString(), event.payload()));
        }
        for (CompletableFuture<?> send : sends) {
            send.get();
        }

        for (OutboxEvent event : batch) {
            events.markAsSent(event.id());
        }
    }
}
