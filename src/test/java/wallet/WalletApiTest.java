package wallet;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class WalletApiTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    private long account(long initial) throws Exception {
        var response = mvc.perform(post("/accounts")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.balancePaise").value(0)).andReturn().getResponse();
        long id = json.readTree(response.getContentAsString()).get("accountId").longValue();
        if (initial > 0) deposit(id, initial);
        return id;
    }

    private void deposit(long id, long amount) throws Exception {
        mvc.perform(post("/accounts/{id}/deposits", id).contentType("application/json")
                .content("{\"amountPaise\":" + amount + "}")).andExpect(status().isOk());
    }

    private MockHttpServletRequestBuilder transfer(long from, long to, long amount) {
        return post("/accounts/transfers").contentType("application/json").content("""
                {"fromAccountId":%d,"toAccountId":%d,"amountPaise":%d}
                """.formatted(from, to, amount));
    }

    private void balance(long id, long expected) throws Exception {
        mvc.perform(get("/accounts/{id}/balance", id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.balancePaise").value(expected));
    }

    @Test void transferUpdatesBothBalances() throws Exception {
        long a = account(1000), b = account(200);
        mvc.perform(transfer(a, b, 300)).andExpect(status().isOk())
                .andExpect(jsonPath("$.accountId").value(a))
                .andExpect(jsonPath("$.balancePaise").value(700));
        balance(a, 700);
        balance(b, 500);
    }

    @Test void insufficientFundsLeavesBothBalancesUnchanged() throws Exception {
        long a = account(100), b = account(200);
        mvc.perform(transfer(a, b, 101)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("insufficient_funds"))
                .andExpect(jsonPath("$.message").isString());
        balance(a, 100);
        balance(b, 200);
    }

    @Test void opposingTransfersConserveMoney() throws Exception {
        long a = account(1000), b = account(1000);
        concurrently(() -> sendTransfers(a, b, 7), () -> sendTransfers(b, a, 3));
        balance(a, 920);
        balance(b, 1080);
    }

    private Void sendTransfers(long from, long to, long amount) throws Exception {
        for (int i = 0; i < 20; i++)
            mvc.perform(transfer(from, to, amount)).andExpect(status().isOk());
        return null;
    }

    @Test void simultaneousRetriesMoveMoneyOnce() throws Exception {
        long a = account(100), b = account(0);
        String key = UUID.randomUUID().toString();
        Callable<Void> retry = () -> {
            var response = mvc.perform(transfer(a, b, 35).header("Idempotency-Key", key));
            if (response.andReturn().getResponse().getStatus() == 409) {
                response.andExpect(jsonPath("$.error").value("concurrent_duplicate"));
            } else {
                response.andExpect(status().isOk()).andExpect(jsonPath("$.balancePaise").value(65));
            }
            return null;
        };
        concurrently(retry, retry);
        mvc.perform(transfer(a, b, 35).header("Idempotency-Key", key)).andExpect(status().isOk())
                .andExpect(jsonPath("$.accountId").value(a)).andExpect(jsonPath("$.balancePaise").value(65));
        mvc.perform(transfer(a, b, 36).header("Idempotency-Key", key)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("idempotency_key_reused"));
        balance(a, 65);
        balance(b, 35);
    }

    @Test void depositReplayReturnsOriginalBalance() throws Exception {
        long id = account(10);
        String key = UUID.randomUUID().toString();
        var request = post("/accounts/{id}/deposits", id).contentType("application/json")
                .header("Idempotency-Key", key).content("{\"amountPaise\":5}");
        mvc.perform(request).andExpect(status().isOk()).andExpect(jsonPath("$.balancePaise").value(15));
        deposit(id, 20);
        mvc.perform(request).andExpect(status().isOk()).andExpect(jsonPath("$.accountId").value(id))
                .andExpect(jsonPath("$.balancePaise").value(15));
        mvc.perform(post("/accounts/{id}/deposits", id).contentType("application/json")
                .header("Idempotency-Key", key).content("{\"amountPaise\":6}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("idempotency_key_reused"));
        balance(id, 35);
    }

    @Test void refusedKeyReplaysAfterFunding() throws Exception {
        long a = account(0), b = account(0);
        String key = UUID.randomUUID().toString();
        mvc.perform(transfer(a, b, 1).header("Idempotency-Key", key)).andExpect(status().isUnprocessableEntity());
        deposit(a, 10);
        mvc.perform(transfer(a, b, 1).header("Idempotency-Key", key)).andExpect(status().isUnprocessableEntity());
        balance(a, 10);
        balance(b, 0);
    }

    private void concurrently(Callable<Void> first, Callable<Void> second) throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        var start = new CyclicBarrier(2);
        try {
            var left = pool.submit(() -> { start.await(5, SECONDS); return first.call(); });
            var right = pool.submit(() -> { start.await(5, SECONDS); return second.call(); });
            left.get(30, SECONDS);
            right.get(30, SECONDS);
        } finally {
            pool.shutdownNow();
        }
    }
}



