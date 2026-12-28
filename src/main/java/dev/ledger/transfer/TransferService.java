package dev.ledger.transfer;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;
import java.util.UUID;

@Service
public class TransferService{

    private final TransferRepository transfers;

    public TransferService(TransferRepository transfers) {
        this.transfers = transfers;
    }

    @Transactional
    public UUID transfer(CreateTransferRequest request, String idempotencyKey) {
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

        Optional<UUID> existing = transfers.findTransferId(idempotencyKey);
        if (existing.isPresent()) {
            return existing.get();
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
                to.currency(), idempotencyKey, "requestHash");
        transfers.saveEntry(UUID.randomUUID(), fromAccountId, transferId,
                "DEBIT", request.amountMinor());
        transfers.saveEntry(UUID.randomUUID(),toAccountId, transferId,
                "CREDIT", request.amountMinor());

        return transferId;
    }

    private LockedAccount lockOrFail(UUID id){
        return transfers.lockAccount(id)
                .orElseThrow(() -> new
                        ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found."));
    }
}
