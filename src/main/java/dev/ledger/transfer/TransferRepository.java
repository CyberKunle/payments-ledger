package dev.ledger.transfer;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public class TransferRepository {

    private final JdbcClient jdbc;

    public TransferRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<LockedAccount> lockAccount(UUID id){
        return jdbc.sql("""
                        SELECT id, balance_minor, currency, is_system 
                        FROM accounts
                        WHERE id = :id
                        FOR UPDATE""")
                .param("id", id)
                .query(LockedAccount.class)
                .optional();
    }

    public void addToBalance(UUID accountId, long change){
        jdbc.sql("""
                UPDATE accounts
                SET balance_minor = balance_minor + :change
                WHERE id =:id
                """)
                .param("change", change)
                .param("id", accountId)
                .update();
    }

    public void saveTransfer(UUID id, UUID fromAccountId, UUID toAccountId, long amountMinor,
                        String currency, String idempotencyKey, String requestHash){
        jdbc.sql("""
                 INSERT INTO transfers (id, from_account_id, to_account_id, amount_minor, 
                                        currency, idempotency_key, request_hash)
                 VALUES (:id, :fromAccountId, :toAccountId, :amountMinor, :currency, 
                         :idempotencyKey, :requestHash)
                 """)
                .param("id", id)
                .param("fromAccountId", fromAccountId)
                .param("toAccountId", toAccountId)
                .param("amountMinor", amountMinor)
                .param("currency", currency)
                .param("idempotencyKey", idempotencyKey)
                .param("requestHash",requestHash)
                .update();
    }

    public void saveEntry(UUID id, UUID accountId, UUID transferId, String direction,
                          long amountMinor){
        jdbc.sql("""
                 INSERT INTO ledger_entries (id, account_id, transfer_id, direction, amount_minor)
                 VALUES (:id, :accountId, :transferId, :direction, :amountMinor)
                 """)
                .param("id", id)
                .param("accountId", accountId)
                .param("transferId", transferId)
                .param("direction", direction)
                .param("amountMinor", amountMinor)
                .update();
    }

    public Optional<ExistingTransfer> findTransfer(String transferKey) {
        return jdbc.sql("""
            SELECT id, request_hash
            FROM transfers
            WHERE idempotency_key = :idempotencyKey
            """)
                .param("idempotencyKey", transferKey)
                .query(ExistingTransfer.class)
                .optional();
    }

    public void saveEvent(UUID id, UUID transferId, String eventType, String payload){
            jdbc.sql("""
                    INSERT INTO outbox_events (id, transfer_id, event_type, payload)
                    VALUES (:id, :transferId, :eventType, :payload)
                    """)
                    .param("id", id)
                    .param("transferId", transferId)
                    .param("eventType", eventType)
                    .param("payload", payload)
                    .update();
    }

    public Optional<TransferDetails> findById(UUID id) {
        return jdbc.sql("""
            SELECT id, from_account_id, to_account_id, amount_minor, currency, created_at
            FROM transfers
            WHERE id = :id
            """)
                .param("id", id)
                .query(TransferDetails.class)
                .optional();
    }
}
