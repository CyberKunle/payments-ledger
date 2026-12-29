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

import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
public class TransferApiTests {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Test
    void createAndTransfer() throws Exception{
        String body = mvc.perform(post("/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                        {"ownerName": "Ada",
                        "currency": "GBP"}"""))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String id = JsonPath.read(body, "$.id");

        mvc.perform(post("/transfers")
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fromAccountId": "00000000-0000-0000-0000-000000000001",
                                "toAccountId": "%s",
                                "amountMinor": 1000,
                                "currency": "GBP"}""".formatted(id)))
                .andExpect(status().isCreated());

        mvc.perform(get("/accounts/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.ownerName").value("Ada"))
                .andExpect(jsonPath("$.currency").value("GBP"))
                .andExpect(jsonPath("$.balanceMinor").value(1000));
    }

    @Test
    void notEnoughMoney() throws Exception{
        String body = mvc.perform(post("/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                        {"ownerName": "Ada",
                        "currency": "GBP"}"""))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String id = JsonPath.read(body, "$.id");

        mvc.perform(post("/transfers")
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fromAccountId": "%s",
                                "toAccountId": "00000000-0000-0000-0000-000000000001",
                                "amountMinor": 1000,
                                "currency": "GBP"}"""
                                .formatted(id)))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.detail").value("Not enough money."));

        mvc.perform(get("/accounts/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.ownerName").value("Ada"))
                .andExpect(jsonPath("$.currency").value("GBP"))
                .andExpect(jsonPath("$.balanceMinor").value(0));
    }

    @Test
    void unknownAccount() throws Exception{
        UUID id = UUID.randomUUID();

        mvc.perform(post("/transfers")
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fromAccountId": "00000000-0000-0000-0000-000000000001",
                                "toAccountId": "%s",
                                "amountMinor": 1000,
                                "currency": "GBP"}"""
                                .formatted(id)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail")
                        .value("Account not found."));
    }

    @Test
    void checkLedgerEntry() throws Exception{
        String body = mvc.perform(post("/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                        {"ownerName": "Ada",
                        "currency": "GBP"}"""))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String id = JsonPath.read(body, "$.id");

        mvc.perform(post("/transfers")
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fromAccountId": "00000000-0000-0000-0000-000000000001",
                                "toAccountId": "%s",
                                "amountMinor": 1000,
                                "currency": "GBP"}""".formatted(id)))
                .andExpect(status().isCreated());

        mvc.perform(get("/accounts/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.ownerName").value("Ada"))
                .andExpect(jsonPath("$.currency").value("GBP"))
                .andExpect(jsonPath("$.balanceMinor").value(1000));

        mvc.perform(post("/transfers")
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fromAccountId": "%s",
                                "toAccountId": "00000000-0000-0000-0000-000000000001",
                                "amountMinor": 300,
                                "currency": "GBP"}""".formatted(id)))
                .andExpect(status().isCreated());

        mvc.perform(get("/accounts/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.ownerName").value("Ada"))
                .andExpect(jsonPath("$.currency").value("GBP"))
                .andExpect(jsonPath("$.balanceMinor").value(700));

        long credits = jdbc.sql("""
                SELECT COALESCE(SUM(amount_minor), 0)
                FROM ledger_entries
                WHERE account_id = :accountId AND direction = 'CREDIT'
                """)
                .param("accountId", UUID.fromString(id))
                .query(Long.class)
                .single();

        long debits = jdbc.sql("""
                SELECT COALESCE(SUM(amount_minor), 0)
                FROM ledger_entries
                WHERE account_id = :accountId AND direction = 'DEBIT'
                """)
                .param("accountId", UUID.fromString(id))
                .query(Long.class)
                .single();

        assertEquals(1000, credits);
        assertEquals(300, debits);
        assertEquals(700, credits - debits);
    }

    @Test
    void debitsEqualsCredits() throws Exception{
        String body = mvc.perform(post("/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                        {"ownerName": "Ada",
                        "currency": "GBP"}"""))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String id = JsonPath.read(body, "$.id");

        String transfer = mvc.perform(post("/transfers")
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fromAccountId": "00000000-0000-0000-0000-000000000001",
                                "toAccountId": "%s",
                                "amountMinor": 1000,
                                "currency": "GBP"}""".formatted(id)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String transferId = JsonPath.read(transfer, "$.id");

        long credits = jdbc.sql("""
                SELECT COALESCE(SUM(amount_minor), 0)
                FROM ledger_entries
                WHERE transfer_id = :transferId AND direction = 'CREDIT'
                """)
                .param("transferId", UUID.fromString(transferId))
                .query(Long.class)
                .single();

        long debits = jdbc.sql("""
                SELECT COALESCE(SUM(amount_minor), 0)
                FROM ledger_entries
                WHERE transfer_id = :transferId AND direction = 'DEBIT'
                """)
                .param("transferId", UUID.fromString(transferId))
                .query(Long.class)
                .single();

        assertEquals(1000, debits);
        assertEquals(credits, debits);
    }

    @Test
    void repeatedRequest() throws Exception{
        String body = mvc.perform(post("/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                        {"ownerName": "Ada",
                        "currency": "GBP"}"""))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String id = JsonPath.read(body, "$.id");
        String key = UUID.randomUUID().toString();

        String firstTransfer = mvc.perform(post("/transfers")
                        .header("Idempotency-key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fromAccountId": "00000000-0000-0000-0000-000000000001",
                                "toAccountId": "%s",
                                "amountMinor": 1000,
                                "currency": "GBP"}""".formatted(id)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String firstId = JsonPath.read(firstTransfer, "$.id");

        String secondTransfer = mvc.perform(post("/transfers")
                        .header("Idempotency-key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fromAccountId": "00000000-0000-0000-0000-000000000001",
                                "toAccountId": "%s",
                                "amountMinor": 1000,
                                "currency": "GBP"}""".formatted(id)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String secondId = JsonPath.read(secondTransfer, "$.id");

        assertEquals(firstId, secondId);

        mvc.perform(get("/accounts/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.ownerName").value("Ada"))
                .andExpect(jsonPath("$.currency").value("GBP"))
                .andExpect(jsonPath("$.balanceMinor").value(1000));
    }

    @Test
    void reusedKeyDifferentDetails() throws Exception{
        String body = mvc.perform(post("/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                        {"ownerName": "Ada",
                        "currency": "GBP"}"""))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String id = JsonPath.read(body, "$.id");
        String key = UUID.randomUUID().toString();

        mvc.perform(post("/transfers")
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                        {"fromAccountId": "00000000-0000-0000-0000-000000000001",
                        "toAccountId": "%s",
                        "amountMinor": 1000,
                        "currency": "GBP"}""".formatted(id)))
                .andExpect(status().isCreated());

        mvc.perform(post("/transfers")
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                        {"fromAccountId": "00000000-0000-0000-0000-000000000001",
                        "toAccountId": "%s",
                        "amountMinor": 5000,
                        "currency": "GBP"}""".formatted(id)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail")
                        .value("Idempotency key already used with different details."));

        mvc.perform(get("/accounts/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.ownerName").value("Ada"))
                .andExpect(jsonPath("$.currency").value("GBP"))
                .andExpect(jsonPath("$.balanceMinor").value(1000));
    }

    @Test
    void twentyCopiesAtOnce() throws Exception{
        String body = mvc.perform(post("/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                        {"ownerName": "Ada",
                        "currency": "GBP"}"""))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String accountId = JsonPath.read(body, "$.id");
        String key = UUID.randomUUID().toString();

        ExecutorService pool = Executors.newFixedThreadPool(20);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<String>> replies = new ArrayList<>();

        for (int i = 0; i < 20; i++) {
            replies.add(pool.submit(() -> {
                start.await();
                return sendTransfer(key, accountId);
            }));
        }
        start.countDown();

        Set<String> ids = new HashSet<>();
        for (Future<String> reply : replies) {
            ids.add(reply.get());
        }
        pool.shutdown();

        assertEquals(1, ids.size());

        mvc.perform(get("/accounts/{id}", accountId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(accountId))
                .andExpect(jsonPath("$.ownerName").value("Ada"))
                .andExpect(jsonPath("$.currency").value("GBP"))
                .andExpect(jsonPath("$.balanceMinor").value(1000));    }

    private String sendTransfer(String key, String accountId) throws Exception{
        String body = mvc.perform(post("/transfers")
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                        {"fromAccountId": "00000000-0000-0000-0000-000000000001",
                        "toAccountId": "%s",
                        "amountMinor": 1000,
                        "currency": "GBP"}""".formatted(accountId)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        return JsonPath.read(body, "$.id");
    }
}
