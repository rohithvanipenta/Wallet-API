package wallet.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import wallet.service.WalletService;

@RestController
@RequestMapping(value = "/accounts", produces = "application/json")
public class WalletController {
    private final WalletService wallet;
    private final KeyedWrites writes;

    WalletController(WalletService wallet, KeyedWrites writes) {
        this.wallet = wallet;
        this.writes = writes;
    }

    record Deposit(@Positive long amountPaise) {}
    record Transfer(@NotNull Long fromAccountId, @NotNull Long toAccountId, @Positive long amountPaise) {}

    @PostMapping
    ResponseEntity<String> create(@RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return writes.run(key, "create", 201, wallet::createAccount);
    }

    @PostMapping("/{id}/deposits")
    ResponseEntity<String> deposit(@PathVariable long id, @Valid @RequestBody Deposit request,
            @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return writes.run(key, "deposit/" + id + "/" + request.amountPaise(), 200,
                () -> wallet.deposit(id, request.amountPaise()));
    }

    @PostMapping("/transfers")
    ResponseEntity<String> transfer(@Valid @RequestBody Transfer request,
            @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return writes.run(key, "transfer/" + request.fromAccountId() + "/" + request.toAccountId()
                + "/" + request.amountPaise(), 200,
                () -> wallet.transfer(request.fromAccountId(), request.toAccountId(), request.amountPaise()));
    }

    @GetMapping("/{id}/balance")
    WalletService.Balance balance(@PathVariable long id) { return wallet.balance(id); }
}


