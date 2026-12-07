package wallet;

import java.nio.file.Path;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.boot.WebApplicationType;
import wallet.api.WalletController;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class WalletRestartTest {
    @Test void accountAndReceiptSurviveRestart(@TempDir Path directory) throws Exception {
        long id;
        try (var app = start(directory)) {
            var mvc = client(app);
            var response = mvc.perform(post("/accounts")).andExpect(status().isCreated())
                    .andReturn().getResponse().getContentAsString();
            id = app.getBean(ObjectMapper.class).readTree(response).get("accountId").longValue();
            deposit(mvc, id);
        }
        try (var app = start(directory)) {
            var mvc = client(app);
            deposit(mvc, id);
            mvc.perform(get("/accounts/{id}/balance", id)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.balancePaise").value(75));
        }
    }

    private ConfigurableApplicationContext start(Path directory) {
        return new SpringApplicationBuilder(WalletApplication.class).web(WebApplicationType.NONE).run(
                "--spring.jpa.hibernate.ddl-auto=update",
                "--spring.datasource.url=jdbc:h2:file:" + directory.resolve("wallet") + ";LOCK_TIMEOUT=10000");
    }

    private MockMvc client(ConfigurableApplicationContext app) {
        return MockMvcBuilders.standaloneSetup(app.getBean(WalletController.class)).build();
    }

    private void deposit(MockMvc mvc, long id) throws Exception {
        mvc.perform(post("/accounts/{id}/deposits", id).header("Idempotency-Key", "deposit-once")
                        .contentType("application/json").content("{\"amountPaise\":75}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.balancePaise").value(75));
    }
}


