package com.transferplatform.account.service;

import com.transferplatform.account.TestcontainersConfiguration;
import com.transferplatform.account.dto.PostingCommand;
import com.transferplatform.account.entity.Account;
import com.transferplatform.account.entity.enums.AccountStatus;
import com.transferplatform.account.entity.enums.LedgerEntryDirection;
import com.transferplatform.account.entity.enums.LedgerTransactionType;
import com.transferplatform.account.exception.BusinessException;
import com.transferplatform.account.exception.ErrorCode;
import com.transferplatform.account.repository.AccountRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
class LedgerTransactionServiceTest {

    @Autowired
    private LedgerTransactionService service;
    @Autowired
    private AccountRepository accountRepository;

    @Test
    void transfer_changesBothBalances() {
        UUID from = createAccount("100", AccountStatus.ACTIVE);
        UUID to = createAccount("0", AccountStatus.ACTIVE);

        service.post(transfer(UUID.randomUUID().toString(), from, to, "30"));

        assertThat(balanceOf(from)).isEqualByComparingTo("70");
        assertThat(balanceOf(to)).isEqualByComparingTo("30");
    }

    @Test
    void transfer_sameReference() {
        UUID from = createAccount("100", AccountStatus.ACTIVE);
        UUID to = createAccount("0", AccountStatus.ACTIVE);

        String reference = UUID.randomUUID().toString();

        var ltx1 = service.post(transfer(reference, from, to, "30"));
        var ltx2 = service.post(transfer(reference, from, to, "30"));

        assertEquals(ltx1.getId(), ltx2.getId());
        assertThat(balanceOf(from)).isEqualByComparingTo("70");
    }

    @Test
    void transfer_sameReference_dataConflict() {
        UUID from = createAccount("100", AccountStatus.ACTIVE);
        UUID to = createAccount("0", AccountStatus.ACTIVE);

        String reference = UUID.randomUUID().toString();

        service.post(transfer(reference, from, to, "30"));
        assertThatThrownBy(() -> service.post(transfer(reference, from, to, "50")))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode())
                                .isEqualTo(ErrorCode.REFERENCE_CONFLICT)
                );
        assertThat(balanceOf(from)).isEqualByComparingTo("70");
    }

    @Test
    void transfer_toBlockedAccount_rollsBackDebit() {
        UUID from = createAccount("100", AccountStatus.ACTIVE);
        UUID to = createAccount("0", AccountStatus.BLOCKED);

        String reference = UUID.randomUUID().toString();

        assertThatThrownBy(() -> service.post(transfer(reference, from, to, "30")))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.ACCOUNT_NOT_ACTIVE));
        assertThat(balanceOf(from)).isEqualByComparingTo("100");
    }

    @Test
    void debit_parallel_neverGoesNegative() throws Exception {
        UUID from = createAccount("100", AccountStatus.ACTIVE);
        UUID to = createAccount("0", AccountStatus.ACTIVE);

        List<Future<Boolean>> results = new ArrayList<>();
        try (var executor = Executors.newFixedThreadPool(20)) {
            for (int i = 0; i < 20; i++) {
                results.add(executor.submit(() -> tryTransfer(from, to, "10")));
            }
        } // здесь ждём завершения всех задач

        int success = 0;
        for (Future<Boolean> result : results) {
            if (result.get()) {
                success++;
            }
        }
        assertThat(success).isEqualTo(10);
        assertThat(balanceOf(from)).isEqualByComparingTo("0");
        assertThat(balanceOf(to)).isEqualByComparingTo("100");
    }

    @Test
    void transfer_unknownAccount_isRejected() {
        UUID from = createAccount("100", AccountStatus.ACTIVE);

        assertError(transfer(UUID.randomUUID().toString(), from, UUID.randomUUID(), "30"),
                ErrorCode.ACCOUNT_NOT_FOUND);
        assertThat(balanceOf(from)).isEqualByComparingTo("100");
    }

    @Test
    void transfer_debitNotEqualToCredit_isRejected() {
        UUID from = createAccount("100", AccountStatus.ACTIVE);
        UUID to = createAccount("0", AccountStatus.ACTIVE);

        assertError(command(debit(from, "1"), credit(to, "50")), ErrorCode.UNBALANCED_TRANSACTION);
        assertThat(balanceOf(from)).isEqualByComparingTo("100");
        assertThat(balanceOf(to)).isEqualByComparingTo("0");
    }

    @Test
    void transfer_betweenCurrencies_isRejected() {
        UUID from = createAccount("100", AccountStatus.ACTIVE);
        UUID to = accountRepository.save(
                Account.openClientAccount(UUID.randomUUID(), "USD", Instant.now())).getId();

        assertError(transfer(UUID.randomUUID().toString(), from, to, "30"), ErrorCode.CURRENCY_MISMATCH);
        assertThat(balanceOf(from)).isEqualByComparingTo("100");
    }

    // без этой проверки Postgres округлит каждую строку отдельно, и появятся лишние деньги
    @Test
    void transfer_tooManyFractionDigits_isRejected() {
        UUID from = createAccount("100", AccountStatus.ACTIVE);
        UUID to = createAccount("0", AccountStatus.ACTIVE);

        assertError(command(debit(from, "1.0001"), credit(to, "0.50005"), credit(to, "0.50005")),
                ErrorCode.INVALID_AMOUNT_PRECISION);
        assertThat(balanceOf(from)).isEqualByComparingTo("100");
    }

    @Test
    void transfer_withFee_sameAccountInTwoLines() {
        UUID from = createAccount("100", AccountStatus.ACTIVE);
        UUID to = createAccount("0", AccountStatus.ACTIVE);
        UUID fee = createAccount("0", AccountStatus.ACTIVE);

        service.post(command(debit(from, "90"), debit(from, "1"), credit(to, "90"), credit(fee, "1")));

        assertThat(balanceOf(from)).isEqualByComparingTo("9");
        assertThat(balanceOf(to)).isEqualByComparingTo("90");
        assertThat(balanceOf(fee)).isEqualByComparingTo("1");
    }

    @Test
    void transfer_parallelSameReference_createsOneTransaction() throws Exception {
        UUID from = createAccount("100", AccountStatus.ACTIVE);
        UUID to = createAccount("0", AccountStatus.ACTIVE);
        String reference = UUID.randomUUID().toString();

        List<Future<UUID>> results = new ArrayList<>();
        try (var executor = Executors.newFixedThreadPool(10)) {
            for (int i = 0; i < 10; i++) {
                results.add(executor.submit(() -> service.post(transfer(reference, from, to, "10")).getId()));
            }
        }

        Set<UUID> transactionIds = new HashSet<>();
        for (Future<UUID> result : results) {
            transactionIds.add(result.get());
        }
        assertThat(transactionIds).hasSize(1);
        assertThat(balanceOf(from)).isEqualByComparingTo("90");
        assertThat(balanceOf(to)).isEqualByComparingTo("10");
    }

    // A -> B и B -> A одновременно: без блокировки в едином порядке был бы deadlock
    @Test
    void transfer_parallelOpposite_noDeadlock() throws Exception {
        UUID first = createAccount("1000", AccountStatus.ACTIVE);
        UUID second = createAccount("1000", AccountStatus.ACTIVE);

        List<Future<Boolean>> results = new ArrayList<>();
        try (var executor = Executors.newFixedThreadPool(10)) {
            for (int i = 0; i < 50; i++) {
                results.add(executor.submit(() -> tryTransfer(first, second, "1")));
                results.add(executor.submit(() -> tryTransfer(second, first, "1")));
            }
        }

        for (Future<Boolean> result : results) {
            assertThat(result.get()).isTrue();
        }
        assertThat(balanceOf(first)).isEqualByComparingTo("1000");
        assertThat(balanceOf(second)).isEqualByComparingTo("1000");
    }

    private void assertError(PostingCommand command, ErrorCode expected) {
        assertThatThrownBy(() -> service.post(command))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }

    private static PostingCommand command(PostingCommand.Line... lines) {
        return new PostingCommand(UUID.randomUUID().toString(), LedgerTransactionType.TRANSFER, "Перевод",
                List.of(lines));
    }

    private static PostingCommand.Line debit(UUID accountId, String amount) {
        return new PostingCommand.Line(accountId, LedgerEntryDirection.DEBIT, new BigDecimal(amount));
    }

    private static PostingCommand.Line credit(UUID accountId, String amount) {
        return new PostingCommand.Line(accountId, LedgerEntryDirection.CREDIT, new BigDecimal(amount));
    }

    private boolean tryTransfer(UUID from, UUID to, String amount) {
        try {
            service.post(transfer(UUID.randomUUID().toString(), from, to, amount));
            return true;
        } catch (BusinessException e) {
            assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INSUFFICIENT_FUNDS);
            return false;
        }
    }

    private UUID createAccount(String balance, AccountStatus status) {
        Account account = Account.openClientAccount(UUID.randomUUID(), "RUB", Instant.now());
        BigDecimal amount = new BigDecimal(balance);
        if (amount.signum() > 0) {
            account.credit(amount);
        }
        if (status == AccountStatus.BLOCKED) {
            account.block();
        }
        return accountRepository.save(account).getId();
    }

    private BigDecimal balanceOf(UUID id) {
        return accountRepository.findById(id).orElseThrow().getBalance();
    }

    private PostingCommand transfer(String reference, UUID from, UUID to, String amount) {
        BigDecimal sum = new BigDecimal(amount);
        return new PostingCommand(reference, LedgerTransactionType.TRANSFER, "Перевод", List.of(
                new PostingCommand.Line(from, LedgerEntryDirection.DEBIT, sum),
                new PostingCommand.Line(to, LedgerEntryDirection.CREDIT, sum)));
    }
}
