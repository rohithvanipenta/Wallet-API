package wallet.api;

import java.util.function.Supplier;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.ResponseEntity;
import wallet.service.IdempotencyRecord;
import wallet.service.IdempotencyRepository;
import wallet.service.WalletService.Balance;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import wallet.domain.InsufficientFundsException;

@Component
class KeyedWrites {
    private final IdempotencyRepository records;
    private final TransactionTemplate transactions;
    private final ObjectMapper json;

    KeyedWrites(IdempotencyRepository records, TransactionTemplate transactions, ObjectMapper json) {
        this.records = records;
        this.transactions = transactions;
        this.json = json;
    }


    ResponseEntity<String> run(String key, String fingerprint, int status, Supplier<Balance> operation) {
        if (key == null) {
            Balance result = operation.get();
            return response(status, result);
        }
        if (key.isBlank() || key.length() > 200)
            throw new IllegalArgumentException("Idempotency-Key must contain 1 to 200 characters");
        return transactions.execute(tx -> {
            var existing = records.findById(key);
            if (existing.isPresent()) return replay(existing.get(), fingerprint);
            var record = new IdempotencyRecord(key, fingerprint);
            records.saveAndFlush(record);
            ResponseEntity<String> result;
            Balance balance = null;
            try {
                balance = operation.get();
                result = response(status, balance);
            } catch (InsufficientFundsException e) {
                result = response(422, ApiErrors.refused(e));
            }
            record.complete(result.getStatusCode().value(), result.getBody(), balance);
            records.saveAndFlush(record);
            return result;
        });
    }

    private ResponseEntity<String> replay(IdempotencyRecord record, String fingerprint) {
        if (!fingerprint.equals(record.fingerprint()))
            return response(409, new ApiErrors.Problem("idempotency_key_reused",
                    "Key already used for a different request"));
        return ResponseEntity.status(record.status()).body(record.body());
    }

    private ResponseEntity<String> response(int status, Object body) {
        try {
            return ResponseEntity.status(status).body(body == null ? null : json.writeValueAsString(body));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot encode wallet response", e);
        }
    }
}



