package dev.ledger.transfer;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/transfers")
public class TransferController {

    private final TransferService transfers;

    public TransferController(TransferService transfers) {
        this.transfers = transfers;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TransferResponse create(
            @RequestHeader("Idempotency-Key") String transferKey,
            @Valid @RequestBody CreateTransferRequest request){
        return new TransferResponse(transfers.transfer(request, transferKey));
    }
}
