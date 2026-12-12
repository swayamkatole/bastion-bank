package dev.bastion.ledger;

import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
public class TransferController {
    private final TransferService transfers;

    public TransferController(TransferService transfers) {
        this.transfers = transfers;
    }

    @PostMapping("/transfers")
    public ResponseEntity<TransferResult> transfer(
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody TransferRequest request) {
        TransferResult result = transfers.transfer(key, request);
        return ResponseEntity.status(result.replayed() ? 200 : 201).body(result);
    }
}
