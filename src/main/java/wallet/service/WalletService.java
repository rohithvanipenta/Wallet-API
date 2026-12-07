package wallet.service;

import java.util.NoSuchElementException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import wallet.domain.*;

@Service
public class WalletService {
    private final AccountRepository accounts;
    public WalletService(AccountRepository accounts) { this.accounts = accounts; }

    public record Balance(long accountId, long balancePaise) {
        static Balance of(Account account) {
            return new Balance(account.getId(), account.getBalancePaise());
        }
    }

    @Transactional
    public Balance createAccount() { return Balance.of(accounts.save(new Account())); }

    @Transactional
    public Balance deposit(long id, long amount) {
        Account.requirePositive(amount);
        Account account = locked(id);
        account.credit(amount);
        return Balance.of(account);
    }

    @Transactional(noRollbackFor = InsufficientFundsException.class)
    public Balance transfer(long from, long to, long amount) {
        Account.requirePositive(amount);
        if (from == to) throw new IllegalArgumentException("Accounts must be different");
        Account first = locked(Math.min(from, to));
        Account second = locked(Math.max(from, to));
        Account source = from < to ? first : second;
        Account destination = from < to ? second : first;
        // Check destination capacity before changing either managed entity.
        Math.addExact(destination.getBalancePaise(), amount);
        source.debit(amount);
        destination.credit(amount);
        return Balance.of(source);
    }

    @Transactional(readOnly = true)
    public Balance balance(long id) {
        return Balance.of(accounts.findById(id).orElseThrow(() -> missing(id)));
    }

    private Account locked(long id) {
        return accounts.findByIdForUpdate(id).orElseThrow(() -> missing(id));
    }

    private NoSuchElementException missing(long id) {
        return new NoSuchElementException("Account " + id + " does not exist");
    }
}

