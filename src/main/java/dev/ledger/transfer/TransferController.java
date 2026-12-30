package dev.ledger.transfer;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@RestController
@RequestMapping("/transfers")
public class TransferController {

    private final TransferService transferService;
    private final TransferRepository transfers;

    public TransferController(TransferService transferService, TransferRepository transfers) {
        this.transferService = transferService;
        this.transfers = transfers;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TransferResponse create(
            @RequestHeader("Idempotency-Key") @NotBlank @Size(max = 100) String transferKey,
            @Valid @RequestBody CreateTransferRequest request){
        try {
            return new TransferResponse(transferService.transfer(request, transferKey));
        } catch (DuplicateKeyException e) {
            // Two requests with the same key but different accounts don't share a lock, so both
            // can pass the key check. The database then rejects the second one.
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Idempotency key already used with different details.");
        }
    }

    @GetMapping("/{id}")
    public TransferDetails getTransfer(@PathVariable UUID id){
        return transfers.findById(id).orElseThrow(() -> new
                ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
