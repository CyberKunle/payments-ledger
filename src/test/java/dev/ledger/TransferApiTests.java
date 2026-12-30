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

    private static final String SYSTEM_ID = "00000000-0000-0000-0000-000000000001";

    @Test
    void createAndTransfer() throws Exception{
        String id = createAccount("Ada");
        sendTransfer(UUID.randomUUID().toString(), SYSTEM_ID, id, 1000);

        mvc.perform(get("/accounts/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.ownerName").value("Ada"))
                .andExpect(jsonPath("$.currency").value("GBP"))
                .andExpect(jsonPath("$.balanceMinor").value(1000));
    }

    @Test
    void notEnoughMoney() throws Exception{
        String accountId = createAccount("Ada");

        mvc.perform(post("/transfers")
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fromAccountId": "%s",
                                "toAccountId": "00000000-0000-0000-0000-000000000001",
                                "amountMinor": 1000,
                                "currency": "GBP"}"""
                                .formatted(accountId)))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.detail").value("Not enough money."));

        assertBalance(accountId, 0);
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
        String accountId = createAccount("Ada");

        sendTransfer(UUID.randomUUID().toString(), SYSTEM_ID, accountId, 1000);
        assertBalance(accountId, 1000);

        sendTransfer(UUID.randomUUID().toString(), accountId, SYSTEM_ID, 300);
        assertBalance(accountId, 700);

        long credits = jdbc.sql("""
                SELECT COALESCE(SUM(amount_minor), 0)
                FROM ledger_entries
                WHERE account_id = :accountId AND direction = 'CREDIT'
                """)
                .param("accountId", UUID.fromString(accountId))
                .query(Long.class)
                .single();

        long debits = jdbc.sql("""
                SELECT COALESCE(SUM(amount_minor), 0)
                FROM ledger_entries
                WHERE account_id = :accountId AND direction = 'DEBIT'
                """)
                .param("accountId", UUID.fromString(accountId))
                .query(Long.class)
                .single();

        assertEquals(1000, credits);
        assertEquals(300, debits);
        assertEquals(700, credits - debits);
    }

    @Test
    void debitsEqualsCredits() throws Exception{
        String accountId = createAccount("Ada");

        String transferId = sendTransfer(UUID.randomUUID().toString(), SYSTEM_ID,
                accountId, 1000);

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
    void repeatedRequest() throws Exception {
        String id = createAccount("Ada");

        String key = UUID.randomUUID().toString();

        String firstTransfer = sendTransfer(key, SYSTEM_ID, id, 1000);
        String secondTransfer = sendTransfer(key, SYSTEM_ID, id, 1000);

        assertEquals(firstTransfer, secondTransfer);
        assertBalance(id, 1000);

    }

    @Test
    void reusedKeyDifferentDetails() throws Exception{
        String accountId = createAccount("Ada");
        String key = UUID.randomUUID().toString();

        sendTransfer(key, SYSTEM_ID, accountId, 1000);

        mvc.perform(post("/transfers")
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                        {"fromAccountId": "00000000-0000-0000-0000-000000000001",
                        "toAccountId": "%s",
                        "amountMinor": 5000,
                        "currency": "GBP"}""".formatted(accountId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail")
                        .value("Idempotency key already used with different details."));

        assertBalance(accountId, 1000);
    }

    @Test
    void twentyCopiesAtOnce() throws Exception{
        String accountId = createAccount("Ada");

        String key = UUID.randomUUID().toString();

        ExecutorService pool = Executors.newFixedThreadPool(20);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<String>> replies = new ArrayList<>();

        for (int i = 0; i < 20; i++) {
            replies.add(pool.submit(() -> {
                start.await();
                return sendTransfer(key, SYSTEM_ID,
                        accountId, 1000);
            }));
        }
        start.countDown();

        Set<String> ids = new HashSet<>();
        for (Future<String> reply : replies) {
            ids.add(reply.get());
        }
        pool.shutdown();

        assertEquals(1, ids.size());
        assertBalance(accountId, 1000);
    }

    @Test
    void transfersInBothDirections() throws Exception{
        String adaAccountId = createAccount("Ada");
        String bobAccountId = createAccount("Bob");

        String adaTransferKey = UUID.randomUUID().toString();
        String bobTransferKey = UUID.randomUUID().toString();

        sendTransfer(adaTransferKey, SYSTEM_ID, adaAccountId, 1000);
        sendTransfer(bobTransferKey, SYSTEM_ID, bobAccountId, 1000);

        ExecutorService pool = Executors.newFixedThreadPool(20);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<String>> replies = new ArrayList<>();

        for (int i = 0; i < 50; i++) {
            replies.add(pool.submit(() -> {
                start.await();
                return sendTransfer(UUID.randomUUID().toString(), adaAccountId, bobAccountId, 10);
            }));
            replies.add(pool.submit(() -> {
                start.await();
                return sendTransfer(UUID.randomUUID().toString(), bobAccountId, adaAccountId, 5);
            }));
        }

        start.countDown();

        Set<String> ids = new HashSet<>();
        for (Future<String> reply : replies) {
            ids.add(reply.get());
        }
        pool.shutdown();

        assertEquals(100, ids.size());

        assertBalance(adaAccountId, 750);
        assertBalance(bobAccountId, 1250);
    }

    @Test
    void transferSavesOneEvent() throws Exception{
        String accountId = createAccount("Ada");
        String key = UUID.randomUUID().toString();

        String transfer1 = sendTransfer(key, SYSTEM_ID, accountId, 1000);
        sendTransfer(key, SYSTEM_ID, accountId, 1000);

        long events = jdbc.sql("""
        SELECT COUNT(*)
        FROM outbox_events
        WHERE transfer_id = :transferId AND event_type = 'TransferCompleted'
        """)
                .param("transferId", UUID.fromString(transfer1))
                .query(Long.class)
                .single();

        assertEquals(1, events);
    }

    @Test
    void entriesComeInPages() throws Exception{
        String accountId = createAccount("Ada");
        sendTransfer(UUID.randomUUID().toString(), SYSTEM_ID, accountId, 100);
        sendTransfer(UUID.randomUUID().toString(), SYSTEM_ID, accountId, 200);
        sendTransfer(UUID.randomUUID().toString(), SYSTEM_ID, accountId, 300);

        mvc.perform(get("/accounts/{id}/entries?page=0&size=2", accountId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].amountMinor").value(300))
                .andExpect(jsonPath("$[1].amountMinor").value(200));
        mvc.perform(get("/accounts/{id}/entries?page=1&size=2", accountId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].amountMinor").value(100));
    }

    @Test
    void entriesForUnknownAccount() throws Exception{
        mvc.perform(get("/accounts/{id}/entries", UUID.randomUUID().toString()))
                .andExpect(status().isNotFound());
    }

    @Test
    void readsBackTransfer() throws Exception{
        String accountId = createAccount("Ada");
        String transferId = sendTransfer(UUID.randomUUID().toString(), SYSTEM_ID,
                accountId, 1000);

        mvc.perform(get("/transfers/{id}", transferId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(transferId))
                .andExpect(jsonPath("$.fromAccountId").value(SYSTEM_ID))
                .andExpect(jsonPath("$.toAccountId").value(accountId))
                .andExpect(jsonPath("$.amountMinor").value(1000))
                .andExpect(jsonPath("$.currency").value("GBP"));
    }

    @Test
    void unknownTransfer() throws Exception{
        mvc.perform(get("/transfers/{id}", UUID.randomUUID().toString()))
                .andExpect(status().isNotFound());
    }

    @Test
    void keyTooLongOrEmpty() throws Exception{
        String accountId = createAccount("Ada");

        assertEquals(400, transferStatus("k".repeat(101), SYSTEM_ID, accountId, "1000"));
        assertEquals(400, transferStatus("", SYSTEM_ID, accountId, "1000"));
        assertBalance(accountId, 0);

        assertEquals(201, transferStatus(UUID.randomUUID() + "k".repeat(64), SYSTEM_ID,
                accountId, "1000"));
    }

    @Test
    void amountWithFraction() throws Exception{
        String accountId = createAccount("Ada");

        assertEquals(400, transferStatus(UUID.randomUUID().toString(), SYSTEM_ID,
                accountId, "10.9"));
        assertBalance(accountId, 0);
    }

    @Test
    void amountTooLarge() throws Exception{
        String accountId = createAccount("Ada");

        assertEquals(400, transferStatus(UUID.randomUUID().toString(), SYSTEM_ID,
                accountId, "1000000001"));
        assertBalance(accountId, 0);
    }

    @Test
    void sameKeyAtOnceDifferentAccounts() throws Exception{
        String ada = createAccount("Ada");
        String bob = createAccount("Bob");
        sendTransfer(UUID.randomUUID().toString(), SYSTEM_ID, ada, 1000);
        sendTransfer(UUID.randomUUID().toString(), SYSTEM_ID, bob, 1000);

        ExecutorService pool = Executors.newFixedThreadPool(2);

        // Repeated because the two requests have to overlap to cause the problem
        for (int i = 0; i < 10; i++) {
            String adaPays = createAccount("Cara");
            String bobPays = createAccount("Dan");
            String key = UUID.randomUUID().toString();
            CountDownLatch start = new CountDownLatch(1);

            Future<Integer> first = pool.submit(() -> {
                start.await();
                return transferStatus(key, ada, adaPays, "10");
            });
            Future<Integer> second = pool.submit(() -> {
                start.await();
                return transferStatus(key, bob, bobPays, "10");
            });
            start.countDown();

            List<Integer> statuses = new ArrayList<>(List.of(first.get(), second.get()));
            Collections.sort(statuses);
            assertEquals(List.of(201, 409), statuses);
        }
        pool.shutdown();

        long left = jdbc.sql("""
                SELECT SUM(balance_minor)
                FROM accounts
                WHERE id IN (:ada, :bob)
                """)
                .param("ada", UUID.fromString(ada))
                .param("bob", UUID.fromString(bob))
                .query(Long.class)
                .single();
        assertEquals(1900, left);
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

    private int transferStatus(String key, String fromId, String toId, String amount) throws Exception{
        return mvc.perform(post("/transfers")
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                        {"fromAccountId": "%s",
                        "toAccountId": "%s",
                        "amountMinor": %s,
                        "currency": "GBP"}""".formatted(fromId, toId, amount)))
                .andReturn().getResponse().getStatus();
    }

    private void assertBalance(String accountId, long expected) throws Exception{
        mvc.perform(get("/accounts/{id}", accountId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balanceMinor").value(expected));
    }
}
