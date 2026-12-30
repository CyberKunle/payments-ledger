package dev.ledger.transfer;

import jakarta.validation.Valid;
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
            @RequestHeader("Idempotency-Key") String transferKey,
            @Valid @RequestBody CreateTransferRequest request){
        return new TransferResponse(transferService.transfer(request, transferKey));
    }

    @GetMapping("/{id}")
    public TransferDetails getTransfer(@PathVariable UUID id){
        return transfers.findById(id).orElseThrow(() -> new
                ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
