package com.transferplatform.account.controller;

import com.jayway.jsonpath.JsonPath;
import com.transferplatform.account.TestcontainersConfiguration;
import com.transferplatform.account.entity.Account;
import com.transferplatform.account.repository.AccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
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
class InternalTransactionControllerTest {

    private static final String URL = "/internal/v1/transactions";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private AccountRepository accountRepository;

    private UUID from;
    private UUID to;
    private String reference;

    @BeforeEach
    void setUp() {
        from = createAccount("100");
        to = createAccount("0");
        reference = UUID.randomUUID().toString();
    }

    @Test
    void post_newTransaction_returns201AndMovesMoney() throws Exception {
        transfer(reference, "30")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.reference").value(reference))
                .andExpect(jsonPath("$.type").value("TRANSFER"))
                .andExpect(jsonPath("$.description").value("Перевод"))
                .andExpect(jsonPath("$.entries.length()").value(2))
                .andExpect(jsonPath("$.entries[0].accountId").value(from.toString()))
                .andExpect(jsonPath("$.entries[0].direction").value("DEBIT"))
                .andExpect(jsonPath("$.entries[0].amount").value("30.00"))
                .andExpect(jsonPath("$.entries[0].currency").value("RUB"))
                .andExpect(jsonPath("$.entries[0].balanceAfter").value("70.00"))
                .andExpect(jsonPath("$.entries[1].accountId").value(to.toString()))
                .andExpect(jsonPath("$.entries[1].direction").value("CREDIT"))
                .andExpect(jsonPath("$.entries[1].balanceAfter").value("30.00"));

        assertBalances("70", "30");
    }

    @Test
    void post_sameRequestTwice_returns200AndSameTransaction() throws Exception {
        String firstId = id(transfer(reference, "30").andExpect(status().isCreated()));

        String secondId = id(transfer(reference, "30").andExpect(status().isOk()));

        assertThat(secondId).isEqualTo(firstId);
        assertBalances("70", "30");
    }

    @Test
    void post_sameReferenceOtherAmount_returns409() throws Exception {
        transfer(reference, "30").andExpect(status().isCreated());

        transfer(reference, "31")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REFERENCE_CONFLICT"));

        assertBalances("70", "30");
    }

    @Test
    void post_notEnoughMoney_returns422() throws Exception {
        transfer(reference, "100.01")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_FUNDS"));

        assertBalances("100", "0");
    }

    @Test
    void post_unknownAccount_returns404() throws Exception {
        send(body(reference, "Перевод", lines(UUID.randomUUID(), to, "30")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));

        assertBalances("100", "0");
    }

    // Тип задаёт сервер: внутренний API проводит только переводы
    @Test
    void post_typeInRequest_isIgnored() throws Exception {
        send("""
                {"reference": "%s", "type": "REVERSAL", "transactionType": "REVERSAL", "lines": %s}
                """.formatted(reference, lines(from, to, "30")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("TRANSFER"));
    }

    // Границы совпадают с размерами колонок
    @Test
    void post_maxLengthReferenceAndDescription_isAccepted() throws Exception {
        String longReference = reference + "r".repeat(128 - reference.length());

        send(body(longReference, "d".repeat(255), lines(from, to, "30"))).andExpect(status().isCreated());
    }

    @ParameterizedTest
    @MethodSource("invalidTexts")
    void post_invalidReferenceOrDescription_returns400(String invalidReference, String description) throws Exception {
        assertValidationError(body(invalidReference, description, lines(from, to, "30")));
    }

    static Stream<Arguments> invalidTexts() {
        return Stream.of(
                Arguments.of("", "Перевод"),
                Arguments.of(" ", "Перевод"),
                Arguments.of("r".repeat(129), "Перевод"),
                Arguments.of("ref", "d".repeat(256)));
    }

    @Test
    void post_withoutReference_returns400() throws Exception {
        assertValidationError("{\"lines\": %s}".formatted(lines(from, to, "30")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "[]", "[null]", "[{}]"})
    void post_invalidLines_returns400(String lines) throws Exception {
        assertValidationError(body(reference, "Перевод", lines));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "1.00001"})
    void post_invalidAmount_returns400(String amount) throws Exception {
        assertValidationError(body(reference, "Перевод", lines(from, to, amount)));
    }

    // Проводки загружаются лениво: без @EntityGraph оба GET упадут с LazyInitializationException
    @Test
    void getById_returnsTransactionWithEntries() throws Exception {
        String id = id(transfer(reference, "30"));

        mockMvc.perform(get(URL + "/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.entries.length()").value(2));
    }

    @Test
    void getByReference_returnsTransactionWithEntries() throws Exception {
        String id = id(transfer(reference, "30"));

        mockMvc.perform(get(URL).param("reference", reference))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.entries.length()").value(2));
    }

    @Test
    void getById_unknown_returns404() throws Exception {
        mockMvc.perform(get(URL + "/{id}", UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TRANSACTION_NOT_FOUND"));
    }

    @Test
    void getByReference_unknown_returns404() throws Exception {
        mockMvc.perform(get(URL).param("reference", reference))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TRANSACTION_NOT_FOUND"));
    }

    @Test
    void reversal_returns201AndReversalOfOriginal() throws Exception {
        String originalId = id(transfer(reference, "30"));
        String reversalReference = UUID.randomUUID().toString();

        reverse(originalId, reversalReference)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reference").value(reversalReference))
                .andExpect(jsonPath("$.type").value("REVERSAL"))
                .andExpect(jsonPath("$.reversalOf").value(originalId))
                .andExpect(jsonPath("$.entries.length()").value(2));

        assertBalances("100", "0");
    }

    @Test
    void reversal_sameRequestTwice_returns200AndSameReversal() throws Exception {
        String originalId = id(transfer(reference, "30"));
        String reversalReference = UUID.randomUUID().toString();
        String firstId = id(reverse(originalId, reversalReference).andExpect(status().isCreated()));

        String secondId = id(reverse(originalId, reversalReference).andExpect(status().isOk()));

        assertThat(secondId).isEqualTo(firstId);
        assertBalances("100", "0");
    }

    @Test
    void reversal_alreadyReversed_returns409() throws Exception {
        String originalId = id(transfer(reference, "30"));
        reverse(originalId, UUID.randomUUID().toString()).andExpect(status().isCreated());

        reverse(originalId, UUID.randomUUID().toString())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_REVERSED"));
    }

    @Test
    void reversal_ofReversal_returns422() throws Exception {
        String originalId = id(transfer(reference, "30"));
        String reversalId = id(reverse(originalId, UUID.randomUUID().toString()));

        reverse(reversalId, UUID.randomUUID().toString())
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("REVERSAL_NOT_ALLOWED"));
    }

    @Test
    void reversal_unknownTransaction_returns404() throws Exception {
        reverse(UUID.randomUUID().toString(), reference)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TRANSACTION_NOT_FOUND"));
    }

    @ParameterizedTest
    @MethodSource("invalidReferences")
    void reversal_invalidReference_returns400(String invalidReference) throws Exception {
        String originalId = id(transfer(reference, "30"));

        reverse(originalId, invalidReference)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        assertBalances("70", "30");
    }

    static Stream<String> invalidReferences() {
        return Stream.of("", " ", "r".repeat(129));
    }

    private ResultActions reverse(String originalId, String reference) throws Exception {
        return mockMvc.perform(post(URL + "/{id}/reversal", originalId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"reference": "%s", "description": "Возврат"}
                        """.formatted(reference)));
    }

    private ResultActions transfer(String reference, String amount) throws Exception {
        return send(body(reference, "Перевод", lines(from, to, amount)));
    }

    private ResultActions send(String body) throws Exception {
        return mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private void assertValidationError(String body) throws Exception {
        send(body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        assertBalances("100", "0");
    }

    private void assertBalances(String expectedFrom, String expectedTo) {
        assertThat(balanceOf(from)).isEqualByComparingTo(expectedFrom);
        assertThat(balanceOf(to)).isEqualByComparingTo(expectedTo);
    }

    private static String body(String reference, String description, String lines) {
        return """
                {"reference": "%s", "description": "%s", "lines": %s}
                """.formatted(reference, description, lines);
    }

     private static String lines(UUID from, UUID to, String amount) {
        return """
                [
                  {"accountId": "%s", "direction": "DEBIT", "amount": "%s"},
                  {"accountId": "%s", "direction": "CREDIT", "amount": "%s"}
                ]
                """.formatted(from, amount, to, amount);
    }

    private static String id(ResultActions result) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
    }

    private UUID createAccount(String balance) {
        Account account = Account.openClientAccount(UUID.randomUUID(), "RUB", Instant.now());
        BigDecimal amount = new BigDecimal(balance);
        if (amount.signum() > 0) {
            account.credit(amount);
        }
        return accountRepository.save(account).getId();
    }

    private BigDecimal balanceOf(UUID accountId) {
        return accountRepository.findById(accountId).orElseThrow().getBalance();
    }
}
