# Wallet-API

With Java 17 and Maven installed, run `mvn spring-boot:run` from this directory. Run the integration suite with `mvn test`.

The test starter excludes Mockito because the default dependency configuration stalled after Spring startup in the verification environment; the integration tests use real services and H2.

The API listens on localhost:8080. Send JSON bodies with Content-Type application/json. Amounts are positive integer paise within the signed 64-bit range.

| Method and path | Body | Success |
| --- | --- | --- |
| POST /accounts | empty | 201 with accountId and balancePaise |
| POST /accounts/{id}/deposits | `{"amountPaise":1000}` | 200 with updated accountId and balancePaise |
| POST /accounts/transfers | `{"fromAccountId":1,"toAccountId":2,"amountPaise":300}` | 200 with the source account ID and its post-transfer balance |
| GET /accounts/{id}/balance | empty | 200 with accountId and balancePaise |

Transfers take two database row locks in ascending account ID order and hold them through commit. Deposits take the same lock on the destination account. Invalid input or overflow returns 400, a missing account returns 404, and insufficient funds returns 422. Errors contain `error` and `message`.

All POST endpoints accept an optional Idempotency-Key header (1–200 characters). If two requests race to insert the same key, the losing insert returns 409 with error code `concurrent_duplicate`. Retry with the same key to retrieve the committed result. Each receipt commits with the operation and records the original response, including insufficient-funds refusals. Reusing the key for different inputs returns 409 with error code `idempotency_key_reused`. A pessimistic locking failure returns 503 with error code `wallet_busy`. Retry with the same key.

Account data and receipts survive restarts under `./data/wallet`. Start from the same directory each time. Most tests use in-memory H2. The restart test uses a temporary database file.

For a production wallet I would add an immutable ledger of postings in the same transaction, so each balance can be audited and independently reconciled.

## Try the endpoints

Run these in Bash against an empty database. Use the IDs returned by the first two requests if they differ from 1 and 2.

```bash
base=http://localhost:8080/accounts
curl -i -X POST "$base"
curl -i -X POST "$base"
curl -i -H 'Content-Type: application/json' -d '{"amountPaise":1000}' "$base/1/deposits"
curl -i -H 'Content-Type: application/json' -H 'Idempotency-Key: transfer-demo-1' -d '{"fromAccountId":1,"toAccountId":2,"amountPaise":300}' "$base/transfers"
curl -i "$base/2/balance"
```

The transfer returns account 1 with 700 paise. The balance read returns account 2 with 300 paise.

## Test coverage

- `transferUpdatesBothBalances` checks the source balance in the 200 response and reads both balances after the transfer.
- `insufficientFundsLeavesBothBalancesUnchanged` checks the 422 response and both original balances.
- `opposingTransfersConserveMoney` checks that transfers in opposite directions complete with the expected balances.
- `simultaneousRetriesMoveMoneyOnce` checks that a shared key moves money once, a retry returns the result, and a changed amount returns 409.
- `depositReplayReturnsOriginalBalance` checks that replay returns the original deposit result after later activity and that changing the amount returns 409.
- `refusedKeyReplaysAfterFunding` checks that a refused transfer stays refused on replay after funding.
- `accountAndReceiptSurviveRestart` checks that balances and deposit receipts survive reopening the database.
- `concurrentTransfersPreserveTotalAndNonnegativeBalances` sends 500 seeded random transfers through the service on 16 workers. It checks that every attempt succeeded or was refused for insufficient funds, at least one succeeded, every balance is nonnegative, and the total is 50,000 paise.
