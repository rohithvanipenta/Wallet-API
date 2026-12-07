package wallet.domain;

import jakarta.persistence.*;
import org.hibernate.annotations.Check;

@Entity
@Check(constraints = "balance_paise >= 0")
public class Account {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "balance_paise", nullable = false)
    private long balancePaise;

    public long getId() { return id; }
    public long getBalancePaise() { return balancePaise; }

    public void credit(long amount) {
        requirePositive(amount);
        balancePaise = Math.addExact(balancePaise, amount);
    }

    public void debit(long amount) {
        requirePositive(amount);
        if (amount > balancePaise) throw new InsufficientFundsException();
        balancePaise -= amount;
    }

    public static void requirePositive(long amount) {
        if (amount <= 0) throw new IllegalArgumentException("amountPaise must be positive");
    }
}
