package dev.ledger.outbox;

import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class OutboxJob {

    private final OutboxRepository events;
    private final KafkaTemplate<String, String> kafka;


    public OutboxJob(OutboxRepository events, KafkaTemplate<String, String> kafka) {
        this.events = events;
        this.kafka = kafka;
    }

    @Scheduled(fixedDelay = 1000)
    @Transactional
    public void sendEvents() throws Exception{
        for (OutboxEvent event : events.findUnsent()){
            kafka.send("transfers", event.transferId().toString(), event.payload()).get();
            events.markAsSent(event.id());
        }
    }
}
