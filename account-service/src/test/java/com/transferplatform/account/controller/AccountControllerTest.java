package com.transferplatform.account.controller;

import com.transferplatform.account.TestcontainersConfiguration;
import com.transferplatform.account.entity.Account;
import com.transferplatform.account.repository.AccountRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class AccountControllerTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private AccountRepository accountRepository;

    @Test
    void open_validRequest_createsAccountForUser() throws Exception {
        UUID userId = UUID.randomUUID();

        mockMvc.perform(post("/api/v1/accounts")
                        .header("X-User-Id", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"currency": "RUB"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.currency").value("RUB"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.balance").value("0.00"));

        List<Account> saved = accountRepository.findByOwnerIdOrderByCreatedAt(userId);
        assertThat(saved).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"currency\": \"XYZ\"}", "{\"currency\": \"rub\"}", "{}"})
    void open_invalidCurrency_returns400(String body) throws Exception {
        mockMvc.perform(post("/api/v1/accounts")
                        .header("X-User-Id", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void get_ownAccount_returnsAccount() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID accountId = createAccount(userId);

        mockMvc.perform(get("/api/v1/accounts/{id}", accountId).header("X-User-Id", userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(accountId.toString()))
                .andExpect(jsonPath("$.balance").value("0.00"));
    }

    @Test
    void get_foreignAccount_returns404() throws Exception {
        UUID accountId = createAccount(UUID.randomUUID());

        mockMvc.perform(get("/api/v1/accounts/{id}", accountId).header("X-User-Id", UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));
    }

    @Test
    void list_returnsOnlyOwnAccounts() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID ownId = createAccount(userId);
        createAccount(UUID.randomUUID());

        mockMvc.perform(get("/api/v1/accounts").header("X-User-Id", userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(ownId.toString()));
    }

    @Test
    void list_withoutUserId_returns400() throws Exception {
        mockMvc.perform(get("/api/v1/accounts"))
                .andExpect(status().isBadRequest());
    }

    private UUID createAccount(UUID ownerId) {
        return accountRepository.save(Account.openClientAccount(ownerId, "RUB", Instant.now())).getId();
    }
}
