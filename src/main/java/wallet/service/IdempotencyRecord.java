package wallet.service;
import jakarta.persistence.*;
import org.springframework.data.domain.Persistable;

@Entity
@Table(name = "request_receipt")
public class IdempotencyRecord implements Persistable<String> {
    @Id @Column(name = "request_key", length = 200)
    private String key;
    private String fingerprint;
    private int status;
    @Column(length = 1024)
    private String body;
    private Long accountId;
    private Long balancePaise;
    @Transient private boolean isNew = true;

    protected IdempotencyRecord() {}
    public IdempotencyRecord(String key, String fingerprint) {
        this.key = key;
        this.fingerprint = fingerprint;
    }

    @Override public String getId() { return key; }
    @Override public boolean isNew() { return isNew; }
    @PostLoad @PostPersist private void markPersisted() { isNew = false; }

    public String fingerprint() { return fingerprint; }
    public String body() { return body; }
    public int status() { return status; }

    public void complete(int status, String body, WalletService.Balance result) {
        this.status = status;
        this.body = body;
        if (result != null) {
            this.accountId = result.accountId();
            this.balancePaise = result.balancePaise();
        }
    }
}


