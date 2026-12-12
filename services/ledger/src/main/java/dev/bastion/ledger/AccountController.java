package dev.bastion.ledger;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/accounts")
public class AccountController {
    public record NewAccount(@NotNull UUID ownerId) {}

    private final AccountRepository accounts;

    public AccountController(AccountRepository accounts) {
        this.accounts = accounts;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Account create(@Valid @RequestBody NewAccount body) {
        return accounts.create(body.ownerId());
    }

    @GetMapping("/{id}")
    public Account get(@PathVariable UUID id) {
        return accounts.findById(id)
            .orElseThrow(() -> new AccountNotFoundException("Account not found"));
    }

    @GetMapping("/{id}/balance")
    public Map<String, Object> balance(@PathVariable UUID id) {
        return Map.of("accountId", id, "balancePaise", get(id).balancePaise());
    }
}
