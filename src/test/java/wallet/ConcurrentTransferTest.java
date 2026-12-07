package wallet;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import wallet.domain.InsufficientFundsException;
import wallet.service.WalletService;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class ConcurrentTransferTest {
    @Autowired WalletService wallet;

    @Test void concurrentTransfersPreserveTotalAndNonnegativeBalances() throws Exception {
        long[] ids = new long[5];
        for (int i = 0; i < ids.length; i++) {
            ids[i] = wallet.createAccount().accountId();
            wallet.deposit(ids[i], 10_000);
        }

        var random = new Random(73);
        var pool = Executors.newFixedThreadPool(16);
        var ready = new CountDownLatch(16);
        var start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        int successes = 0;
        int refusals = 0;
        try {
            for (int i = 0; i < 500; i++) {
                int from = random.nextInt(ids.length);
                int offset = 1 + random.nextInt(ids.length - 1);
                int to = (from + offset) % ids.length;
                int amount = 1 + random.nextInt(3000);
                results.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    try {
                        wallet.transfer(ids[from], ids[to], amount);
                        return true;
                    } catch (InsufficientFundsException refused) {
                        return false;
                    }
                }));
            }
            assertTrue(ready.await(10, SECONDS), "Workers failed to reach the start latch");
            start.countDown();
            for (var result : results) {
                if (result.get(30, SECONDS)) successes++;
                else refusals++;
            }
        } finally {
            start.countDown();
            pool.shutdownNow();
        }

        assertEquals(500, successes + refusals);
        assertTrue(successes > 0);
        long total = 0;
        for (long id : ids) {
            long balance = wallet.balance(id).balancePaise();
            assertTrue(balance >= 0, "Negative balance on account " + id);
            total += balance;
        }
        assertEquals(50_000, total);
    }
}
