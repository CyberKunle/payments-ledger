package dev.ledger.totals;

import dev.ledger.transfer.TransferCompleted;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.time.ZoneOffset;

@Component
public class TotalsConsumer {

    private final TotalsRepository totals;
    private final JsonMapper json;

    public TotalsConsumer(TotalsRepository totals, JsonMapper json) {
        this.totals = totals;
        this.json = json;
    }

    @KafkaListener(topics = "transfers", groupId = "daily-totals")
    @Transactional
    public void receive(String message) {
        TransferCompleted event = json.readValue(message, TransferCompleted.class);

        if (!totals.markAsProcessed(event.eventId())) {
            return;
        }

        LocalDate day = event.completedAt().atZone(ZoneOffset.UTC).toLocalDate();
        totals.addToTotal(day, event.currency(), event.amountMinor());
    }
}
