package com.transferplatform.account.controller;

import com.jayway.jsonpath.JsonPath;
import com.transferplatform.account.TestcontainersConfiguration;
import com.transferplatform.account.config.SystemAccountsProperties;
import com.transferplatform.account.entity.Account;
import com.transferplatform.account.repository.AccountRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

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
    @Autowired
    private SystemAccountsProperties systemAccounts;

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

    @ParameterizedTest
    @ValueSource(strings = {"RUB", "USD", "EUR"})
    void deposit_movesMoneyFromSystemAccountToClient(String currency) throws Exception {
        UUID userId = UUID.randomUUID();
        UUID accountId = createAccount(userId, currency);
        UUID systemAccountId = systemAccounts.externalDeposits().get(currency);
        BigDecimal systemBalanceBefore = balanceOf(systemAccountId);

        deposit(userId, accountId, "key-1", "100.50")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.transactionId").isNotEmpty())
                .andExpect(jsonPath("$.accountId").value(accountId.toString()))
                .andExpect(jsonPath("$.createdAt").isNotEmpty());

        assertThat(balanceOf(accountId)).isEqualByComparingTo("100.50");
        assertThat(balanceOf(systemAccountId))
                .isEqualByComparingTo(systemBalanceBefore.subtract(new BigDecimal("100.50")));
    }

    @Test
    void deposit_sameKeyTwice_increasesBalanceOnce() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID accountId = createAccount(userId);

        String firstId = transactionId(deposit(userId, accountId, "key-1", "100"));
        String secondId = transactionId(deposit(userId, accountId, "key-1", "100.00"));

        assertThat(secondId).isEqualTo(firstId);
        assertThat(balanceOf(accountId)).isEqualByComparingTo("100");
    }

    @Test
    void deposit_differentKeys_increasesBalanceTwice() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID accountId = createAccount(userId);

        deposit(userId, accountId, "key-1", "100").andExpect(status().isCreated());
        deposit(userId, accountId, "key-2", "100").andExpect(status().isCreated());

        assertThat(balanceOf(accountId)).isEqualByComparingTo("200");
    }

    @Test
    void deposit_sameKeyOtherAmount_returns409() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID accountId = createAccount(userId);

        deposit(userId, accountId, "key-1", "100").andExpect(status().isCreated());
        deposit(userId, accountId, "key-1", "50")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REFERENCE_CONFLICT"));

        assertThat(balanceOf(accountId)).isEqualByComparingTo("100");
    }

    @Test
    void deposit_sameKeyFromDifferentClients_bothSucceed() throws Exception {
        UUID firstUser = UUID.randomUUID();
        UUID secondUser = UUID.randomUUID();
        UUID firstAccount = createAccount(firstUser);
        UUID secondAccount = createAccount(secondUser);

        deposit(firstUser, firstAccount, "key-1", "100").andExpect(status().isCreated());
        deposit(secondUser, secondAccount, "key-1", "7").andExpect(status().isCreated());

        assertThat(balanceOf(firstAccount)).isEqualByComparingTo("100");
        assertThat(balanceOf(secondAccount)).isEqualByComparingTo("7");
    }

    @Test
    void deposit_foreignAccount_returns404() throws Exception {
        UUID accountId = createAccount(UUID.randomUUID());

        deposit(UUID.randomUUID(), accountId, "key-1", "100")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));

        assertThat(balanceOf(accountId)).isEqualByComparingTo("0");
    }

    @Test
    void deposit_blockedAccount_returns422() throws Exception {
        UUID userId = UUID.randomUUID();
        Account account = Account.openClientAccount(userId, "RUB", Instant.now());
        account.block();
        UUID accountId = accountRepository.save(account).getId();

        deposit(userId, accountId, "key-1", "100")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_ACTIVE"));

        assertThat(balanceOf(accountId)).isEqualByComparingTo("0");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "1.00001", "1e20"})
    void deposit_invalidAmount_returns400(String amount) throws Exception {
        UUID userId = UUID.randomUUID();
        UUID accountId = createAccount(userId);

        deposit(userId, accountId, "key-1", amount)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        assertThat(balanceOf(accountId)).isEqualByComparingTo("0");
    }

    @Test
    void deposit_tooManyDigitsForCurrency_returns400() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID accountId = createAccount(userId);

        deposit(userId, accountId, "key-1", "1.001")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_AMOUNT_PRECISION"));

        assertThat(balanceOf(accountId)).isEqualByComparingTo("0");
    }

    @Test
    void deposit_maxLengthKey_isAccepted() throws Exception {
        UUID userId = UUID.randomUUID();

        deposit(userId, createAccount(userId), "k".repeat(64), "100").andExpect(status().isCreated());
    }

    @ParameterizedTest
    @MethodSource("invalidKeys")
    void deposit_invalidKey_returns400(String key) throws Exception {
        UUID userId = UUID.randomUUID();

        deposit(userId, createAccount(userId), key, "100")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    static Stream<String> invalidKeys() {
        return Stream.of(" ", "k".repeat(65));
    }

    @Test
    void deposit_withoutKey_returns400() throws Exception {
        UUID userId = UUID.randomUUID();

        mockMvc.perform(post("/api/v1/accounts/{id}/deposits", createAccount(userId))
                        .header("X-User-Id", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": \"100\"}"))
                .andExpect(status().isBadRequest());
    }

    private ResultActions deposit(UUID userId, UUID accountId, String key, String amount) throws Exception {
        return mockMvc.perform(post("/api/v1/accounts/{id}/deposits", accountId)
                .header("X-User-Id", userId)
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\": \"%s\"}".formatted(amount)));
    }

    private static String transactionId(ResultActions result) throws Exception {
        String body = result.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.transactionId");
    }

    private BigDecimal balanceOf(UUID accountId) {
        return accountRepository.findById(accountId).orElseThrow().getBalance();
    }

    private UUID createAccount(UUID ownerId) {
        return createAccount(ownerId, "RUB");
    }

    private UUID createAccount(UUID ownerId, String currency) {
        return accountRepository.save(Account.openClientAccount(ownerId, currency, Instant.now())).getId();
    }
}
