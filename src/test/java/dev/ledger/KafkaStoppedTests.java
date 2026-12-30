package dev.ledger;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.kafka.KafkaContainer;

import java.time.Duration;
import java.util.UUID;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
public class KafkaStoppedTests {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    private KafkaContainer kafka;

    private static final String SYSTEM_ID = "00000000-0000-0000-0000-000000000001";

    @Test
    void transferWorksWhenKafkaIsStopped() throws Exception{
        String accountId = createAccount("Ada");
        kafka.getDockerClient().pauseContainerCmd(kafka.getContainerId()).exec();
        String transferId;

        try{
            transferId = sendTransfer(UUID.randomUUID().toString(), SYSTEM_ID, accountId,
                    1000);
            Thread.sleep(3000);
            long events = jdbc.sql("""
        SELECT COUNT(*)
        FROM outbox_events
        WHERE transfer_id = :transferId AND published_at IS NULL
        """)
                    .param("transferId", UUID.fromString(transferId))
                    .query(Long.class)
                    .single();
            assertEquals(1, events);
        }finally {
            kafka.getDockerClient().unpauseContainerCmd(kafka.getContainerId()).exec();
        }
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            long processed = jdbc.sql("""
        SELECT COUNT(*)
        FROM processed_events
        WHERE event_id = (SELECT id FROM outbox_events WHERE transfer_id = :transferId)
        """)
                    .param("transferId", UUID.fromString(transferId))
                    .query(Long.class)
                    .single();
            assertEquals(1, processed);
        });
    }

    private String createAccount(String ownerName) throws Exception{
        String body = mvc.perform(post("/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                        {"ownerName": "%s",
                        "currency": "GBP"}""".formatted(ownerName)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        return JsonPath.read(body, "$.id");
    }

    private String sendTransfer(String key, String fromId, String toId, long amount) throws Exception{
        String body = mvc.perform(post("/transfers")
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                        {"fromAccountId": "%s",
                        "toAccountId": "%s",
                        "amountMinor": %d,
                        "currency": "GBP"}""".formatted(fromId, toId, amount)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        return JsonPath.read(body, "$.id");
    }
}
