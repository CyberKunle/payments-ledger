package dev.ledger.account;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/accounts")
public class AccountController {

    private final AccountRepository accounts;
    private final EntryRepository entries;

    public AccountController(AccountRepository accounts, EntryRepository entries) {
        this.accounts = accounts;
        this.entries = entries;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AccountResponse create(@Valid @RequestBody CreateAccountRequest request){
        Account account = new Account(request.ownerName(), request.currency());
        Account saved = accounts.save(account);
        return AccountResponse.from(saved);
    }

    @GetMapping("/{id}")
    public AccountResponse getAccount(@PathVariable UUID id){
        Account account = accounts.findById(id)
                .orElseThrow(() -> new
                        ResponseStatusException(HttpStatus.NOT_FOUND));
        return AccountResponse.from(account);
    }

    @GetMapping("/{id}/entries")
    public List<EntryResponse> getEntries(@PathVariable UUID id,
                                          @RequestParam(defaultValue = "0") @Min(0) int page,
                                          @RequestParam(defaultValue = "20") @Min(1) @Max(100)
                                       int size){
        if (!accounts.existsById(id)){
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }else {
            return entries.findEntries(id, page, size);
        }
    }
}
