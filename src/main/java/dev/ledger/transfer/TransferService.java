package dev.ledger.transfer;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

@Service
public class TransferService{

    private final TransferRepository transfers;
    private final JsonMapper json;

    public TransferService(TransferRepository transfers, JsonMapper json) {
        this.transfers = transfers;
        this.json = json;
    }

    @Transactional
    public UUID transfer(CreateTransferRequest request, String idempotencyKey) {
        String requestHash = hash(request);
        UUID fromAccountId = request.fromAccountId();
        UUID toAccountId = request.toAccountId();

        if (fromAccountId.equals(toAccountId)){
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Accounts must be different.");
        }

        boolean fromFirst = fromAccountId.compareTo(toAccountId) < 0;
        LockedAccount first = lockOrFail(fromFirst ? fromAccountId : toAccountId);
        LockedAccount second = lockOrFail(fromFirst ? toAccountId : fromAccountId);

        LockedAccount from = fromFirst ? first : second;
        LockedAccount to = fromFirst ? second : first;

        Optional<ExistingTransfer> existing = transfers.findTransfer(idempotencyKey);
        if (existing.isPresent()) {
            if (!existing.get().requestHash().equals(requestHash)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Idempotency key already used with different details.");
            }
            return existing.get().id();
        }

        if (!from.currency().equals(request.currency()) ||
        !to.currency().equals(request.currency())){
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "Currencies must match.");
        }

        if (!from.isSystem() && from.balanceMinor() < request.amountMinor()){
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "Not enough money.");
        }

        UUID transferId = UUID.randomUUID();

        transfers.addToBalance(from.id(), -request.amountMinor());
        transfers.addToBalance(to.id(), request.amountMinor());
        transfers.saveTransfer(transferId, from.id(), to.id(), request.amountMinor(),
                to.currency(), idempotencyKey, requestHash);
        transfers.saveEntry(UUID.randomUUID(), fromAccountId, transferId,
                "DEBIT", request.amountMinor());
        transfers.saveEntry(UUID.randomUUID(),toAccountId, transferId,
                "CREDIT", request.amountMinor());

        UUID eventId = UUID.randomUUID();
        TransferCompleted event = new TransferCompleted(
                eventId, transferId, request.amountMinor(), request.currency(), Instant.now());

        transfers.saveEvent(eventId, transferId, "TransferCompleted",
                json.writeValueAsString(event));

        return transferId;
    }

    private LockedAccount lockOrFail(UUID id){
        return transfers.lockAccount(id)
                .orElseThrow(() -> new
                        ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found."));
    }

    private String hash(CreateTransferRequest request) {
        String details = request.fromAccountId() + "|" + request.toAccountId()
                + "|" + request.amountMinor() + "|" + request.currency();
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256")
                    .digest(details.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
