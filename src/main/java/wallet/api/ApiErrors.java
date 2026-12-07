package wallet.api;

import java.util.NoSuchElementException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import wallet.domain.InsufficientFundsException;

@RestControllerAdvice
public class ApiErrors {
    record Problem(String error, String message) {}
    static Problem refused(InsufficientFundsException e) {
        return new Problem("insufficient_funds", e.getMessage());
    }

    @ExceptionHandler(InsufficientFundsException.class)
    ResponseEntity<Problem> insufficient(InsufficientFundsException e) {
        return ResponseEntity.unprocessableEntity().body(refused(e));
    }

    @ExceptionHandler(NoSuchElementException.class)
    ResponseEntity<Problem> missing(NoSuchElementException e) {
        return ResponseEntity.status(404).body(new Problem("account_not_found", e.getMessage()));
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class, IllegalArgumentException.class, ArithmeticException.class})
    ResponseEntity<Problem> invalid(Exception e) {
        String message = e instanceof IllegalArgumentException ? e.getMessage()
                : "Check account IDs and use a positive integer amount within the supported range";
        return ResponseEntity.badRequest().body(new Problem("invalid_request", message));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<Problem> concurrentDuplicate() {
        return ResponseEntity.status(409).body(new Problem("concurrent_duplicate",
                "Another request claimed this key. Retry with the same key."));
    }

    @ExceptionHandler(PessimisticLockingFailureException.class)
    ResponseEntity<Problem> busy() {
        return ResponseEntity.status(503).body(new Problem("wallet_busy", "Retry the request"));
    }
}


