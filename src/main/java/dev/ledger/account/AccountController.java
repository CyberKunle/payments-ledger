package dev.ledger.account;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@RestController
@RequestMapping("/accounts")
public class AccountController {

    private final AccountRepository accounts;

    public AccountController(AccountRepository accounts) {
        this.accounts = accounts;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AccountResponse create(@Valid @RequestBody CreateAccountRequest request){
        Account account = new Account(request.ownerName(), request.currency());
        Account saved = accounts.save(account);
        return AccountResponse.from(saved);
    }

    @GetMapping("/{id}")
    public AccountResponse get(@PathVariable UUID id){
        Account account = accounts.findById(id)
                .orElseThrow(() -> new
                        ResponseStatusException(HttpStatus.NOT_FOUND));
        return AccountResponse.from(account);
    }
}
