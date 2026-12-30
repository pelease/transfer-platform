package com.transferplatform.account.service;

import com.transferplatform.account.TestcontainersConfiguration;
import com.transferplatform.account.dto.PostingCommand;
import com.transferplatform.account.dto.PostingResult;
import com.transferplatform.account.dto.request.PostTransactionReversalRequest;
import com.transferplatform.account.entity.Account;
import com.transferplatform.account.entity.LedgerEntry;
import com.transferplatform.account.entity.LedgerTransaction;
import com.transferplatform.account.entity.enums.AccountStatus;
import com.transferplatform.account.entity.enums.LedgerEntryDirection;
import com.transferplatform.account.entity.enums.LedgerTransactionType;
import com.transferplatform.account.exception.BusinessException;
import com.transferplatform.account.exception.ErrorCode;
import com.transferplatform.account.repository.AccountRepository;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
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
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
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

        var ltx1 = service.post(transfer(reference, from, to, "30")).transaction();
        var ltx2 = service.post(transfer(reference, from, to, "30")).transaction();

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

        assertErrorPost(transfer(UUID.randomUUID().toString(), from, UUID.randomUUID(), "30"),
                ErrorCode.ACCOUNT_NOT_FOUND);
        assertThat(balanceOf(from)).isEqualByComparingTo("100");
    }

    @Test
    void transfer_debitNotEqualToCredit_isRejected() {
        UUID from = createAccount("100", AccountStatus.ACTIVE);
        UUID to = createAccount("0", AccountStatus.ACTIVE);

        assertErrorPost(command(debit(from, "1"), credit(to, "50")), ErrorCode.UNBALANCED_TRANSACTION);
        assertThat(balanceOf(from)).isEqualByComparingTo("100");
        assertThat(balanceOf(to)).isEqualByComparingTo("0");
    }

    @Test
    void transfer_betweenCurrencies_isRejected() {
        UUID from = createAccount("100", AccountStatus.ACTIVE);
        UUID to = accountRepository.save(
                Account.openClientAccount(UUID.randomUUID(), "USD", Instant.now())).getId();

        assertErrorPost(transfer(UUID.randomUUID().toString(), from, to, "30"), ErrorCode.CURRENCY_MISMATCH);
        assertThat(balanceOf(from)).isEqualByComparingTo("100");
    }

    // без этой проверки Postgres округлит каждую строку отдельно, и появятся лишние деньги
    @Test
    void transfer_tooManyFractionDigits_isRejected() {
        UUID from = createAccount("100", AccountStatus.ACTIVE);
        UUID to = createAccount("0", AccountStatus.ACTIVE);

        assertErrorPost(command(debit(from, "1.0001"), credit(to, "0.50005"), credit(to, "0.50005")),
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
                results.add(executor.submit(() -> service.post(transfer(reference, from, to, "10")).transaction().getId()));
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

    @Test
    void transfer_reverseTransaction() {
        UUID from = createAccount("100", AccountStatus.ACTIVE);
        UUID to = createAccount("0", AccountStatus.ACTIVE);
        String reference = UUID.randomUUID().toString();

        var postingResult = service.post(transfer(UUID.randomUUID().toString(), from, to, "30"));
        var reverseResult = service.postReversal(postingResult.transaction().getId(), new PostTransactionReversalRequest(reference, "Возврат транзакции"));

        var ltx = service.getById(reverseResult.transaction().getId());
        assertThat(ltx.getReversalOf()).isEqualTo(postingResult.transaction().getId());
        assertThat(balanceOf(from)).isEqualByComparingTo("100");
        assertThat(balanceOf(to)).isEqualByComparingTo("0");
    }

    @Test
    void transfer_reverseTransaction_oneAccountIsBlocked() {
        UUID from = createAccount("100", AccountStatus.ACTIVE);
        UUID to = createAccount("0", AccountStatus.ACTIVE);
        String reference = UUID.randomUUID().toString();

        var postingResult = service.post(transfer(UUID.randomUUID().toString(), from, to, "30"));
        updateAccount(from, Account::block);
        var reverseResult = service.postReversal(postingResult.transaction().getId(), new PostTransactionReversalRequest(reference, "Возврат транзакции"));

        var ltx = service.getById(reverseResult.transaction().getId());
        assertThat(ltx.getReversalOf()).isEqualTo(postingResult.transaction().getId());
        assertThat(balanceOf(from)).isEqualByComparingTo("100");
        assertThat(balanceOf(to)).isEqualByComparingTo("0");
    }

    @Test
    void transfer_reverseTransaction_oneAccountIsNotEnoughBalance() {
        UUID from = createAccount("100", AccountStatus.ACTIVE);
        UUID to = createAccount("0", AccountStatus.ACTIVE);
        UUID thirdAccount = createAccount("0", AccountStatus.ACTIVE);

        var postingResult = service.post(transfer(UUID.randomUUID().toString(), from, to, "30"));
        service.post(transfer(UUID.randomUUID().toString(), to, thirdAccount, "30"));
        assertErrorPostReversal(postingResult.transaction().getId(), ErrorCode.INSUFFICIENT_FUNDS);

        assertThat(balanceOf(from)).isEqualByComparingTo("70");
        assertThat(balanceOf(to)).isEqualByComparingTo("0");
        assertThat(balanceOf(thirdAccount)).isEqualByComparingTo("30");
    }

    @Test
    void transfer_parallelSameReference_reverseTransaction() throws Exception {
        UUID from = createAccount("100", AccountStatus.ACTIVE);
        UUID to = createAccount("0", AccountStatus.ACTIVE);
        String referenceCreate = UUID.randomUUID().toString();
        String referenceReverse = UUID.randomUUID().toString();

        LedgerTransaction ltx = service.post(transfer(referenceCreate, from, to, "10")).transaction();

        List<Future<UUID>> results = new ArrayList<>();
        try (var executor = Executors.newFixedThreadPool(10)) {
            for (int i = 0; i < 10; i++) {
                results.add(executor.submit(() -> service.postReversal(ltx.getId(), new PostTransactionReversalRequest(referenceReverse, "Возврат транзакции")).transaction().getId()));
            }
        }

        Set<UUID> transactionIds = new HashSet<>();
        for (Future<UUID> result : results) {
            transactionIds.add(result.get());
        }
        assertThat(transactionIds).hasSize(1);
        assertThat(balanceOf(from)).isEqualByComparingTo("100");
        assertThat(balanceOf(to)).isEqualByComparingTo("0");
    }

    @Test
    void reversal_savesOppositeEntries() {
        UUID from = createAccount("100", AccountStatus.ACTIVE);
        UUID to = createAccount("0", AccountStatus.ACTIVE);
        UUID originalId = postTransfer(from, to, "30");
        String reference = UUID.randomUUID().toString();

        reverse(originalId, reference);

        LedgerTransaction saved = service.getByReference(reference);
        assertThat(saved.getType()).isEqualTo(LedgerTransactionType.REVERSAL);
        assertThat(saved.getReversalOf()).isEqualTo(originalId);
        assertThat(saved.getEntries())
                .extracting(LedgerEntry::getAccountId, LedgerEntry::getDirection)
                .containsExactlyInAnyOrder(
                        tuple(from, LedgerEntryDirection.CREDIT),
                        tuple(to, LedgerEntryDirection.DEBIT));
        assertThat(saved.getEntries())
                .allSatisfy(entry -> assertThat(entry.getAmount()).isEqualByComparingTo("30"));
    }

    @Test
    void reversal_sameReferenceTwice_returnsSameReversal() {
        UUID from = createAccount("100", AccountStatus.ACTIVE);
        UUID to = createAccount("100", AccountStatus.ACTIVE);
        UUID originalId = postTransfer(from, to, "30");
        String reference = UUID.randomUUID().toString();

        PostingResult first = reverse(originalId, reference);
        PostingResult second = reverse(originalId, reference);

        assertThat(first.created()).isTrue();
        assertThat(second.created()).isFalse();
        assertThat(second.transaction().getId()).isEqualTo(first.transaction().getId());
        assertThat(balanceOf(from)).isEqualByComparingTo("100");
        assertThat(balanceOf(to)).isEqualByComparingTo("100");
    }

    @Test
    void reversal_alreadyReversed_isRejected() {
        UUID from = createAccount("100", AccountStatus.ACTIVE);
        UUID to = createAccount("100", AccountStatus.ACTIVE);
        UUID originalId = postTransfer(from, to, "30");
        reverse(originalId, UUID.randomUUID().toString());

        assertErrorPostReversal(originalId, ErrorCode.ALREADY_REVERSED);

        assertThat(balanceOf(from)).isEqualByComparingTo("100");
        assertThat(balanceOf(to)).isEqualByComparingTo("100");
    }

    @Test
    void reversal_ofReversal_isRejected() {
        UUID from = createAccount("100", AccountStatus.ACTIVE);
        UUID to = createAccount("0", AccountStatus.ACTIVE);
        UUID originalId = postTransfer(from, to, "30");
        UUID reversalId = reverse(originalId, UUID.randomUUID().toString()).transaction().getId();

        assertErrorPostReversal(reversalId, ErrorCode.REVERSAL_NOT_ALLOWED);

        assertThat(balanceOf(from)).isEqualByComparingTo("100");
        assertThat(balanceOf(to)).isEqualByComparingTo("0");
    }

    @Test
    void reversal_unknownTransaction_isRejected() {
        assertErrorPostReversal(UUID.randomUUID(), ErrorCode.TRANSACTION_NOT_FOUND);
    }

    @Test
    void reversal_referenceOfOtherReversal_isRejected() {
        UUID from = createAccount("100", AccountStatus.ACTIVE);
        UUID to = createAccount("0", AccountStatus.ACTIVE);
        UUID firstId = postTransfer(from, to, "10");
        UUID secondId = postTransfer(from, to, "10");
        String reference = UUID.randomUUID().toString();
        reverse(firstId, reference);

        assertError(() -> reverse(secondId, reference), ErrorCode.REFERENCE_CONFLICT);

        assertThat(balanceOf(from)).isEqualByComparingTo("90");
        assertThat(balanceOf(to)).isEqualByComparingTo("10");
    }

    @Test
    void reversal_blockedRecipient_returnsMoney() {
        UUID from = createAccount("100", AccountStatus.ACTIVE);
        UUID to = createAccount("0", AccountStatus.ACTIVE);
        UUID originalId = postTransfer(from, to, "30");
        updateAccount(to, Account::block);

        reverse(originalId, UUID.randomUUID().toString());

        assertThat(balanceOf(from)).isEqualByComparingTo("100");
        assertThat(balanceOf(to)).isEqualByComparingTo("0");
    }

    @Test
    void reversal_closedAccount_isRejected() {
        UUID from = createAccount("30", AccountStatus.ACTIVE);
        UUID to = createAccount("0", AccountStatus.ACTIVE);
        UUID originalId = postTransfer(from, to, "30");
        updateAccount(from, Account::close);

        assertErrorPostReversal(originalId, ErrorCode.ACCOUNT_NOT_ACTIVE);

        assertThat(balanceOf(from)).isEqualByComparingTo("0");
        assertThat(balanceOf(to)).isEqualByComparingTo("30");
    }

    @Test
    void reversal_parallelDifferentReferences_onlyOneSucceeds() throws Exception {
        UUID from = createAccount("100", AccountStatus.ACTIVE);
        UUID to = createAccount("1000", AccountStatus.ACTIVE);
        UUID originalId = postTransfer(from, to, "10");

        List<Future<Boolean>> results = new ArrayList<>();
        try (var executor = Executors.newFixedThreadPool(10)) {
            for (int i = 0; i < 10; i++) {
                results.add(executor.submit(() -> tryReverse(originalId)));
            }
        }

        int succeeded = 0;
        for (Future<Boolean> result : results) {
            if (result.get()) {
                succeeded++;
            }
        }
        assertThat(succeeded).isEqualTo(1);
        assertThat(balanceOf(from)).isEqualByComparingTo("100");
        assertThat(balanceOf(to)).isEqualByComparingTo("1000");
    }

    private UUID postTransfer(UUID from, UUID to, String amount) {
        return service.post(transfer(UUID.randomUUID().toString(), from, to, amount)).transaction().getId();
    }

    private PostingResult reverse(UUID originalId, String reference) {
        return service.postReversal(originalId, new PostTransactionReversalRequest(reference, "Возврат"));
    }

    private boolean tryReverse(UUID originalId) {
        try {
            reverse(originalId, UUID.randomUUID().toString());
            return true;
        } catch (BusinessException e) {
            assertThat(e.getErrorCode()).isEqualTo(ErrorCode.ALREADY_REVERSED);
            return false;
        }
    }

    private void updateAccount(UUID id, Consumer<Account> change) {
        Account account = accountRepository.findById(id).orElseThrow();
        change.accept(account);
        accountRepository.save(account);
    }

    private static void assertError(ThrowingCallable action, ErrorCode expected) {
        assertThatThrownBy(action)
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }

    private void assertErrorPost(PostingCommand command, ErrorCode expected) {
        assertThatThrownBy(() -> service.post(command))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }

    private void assertErrorPostReversal(UUID originalId, ErrorCode expected) {
        assertThatThrownBy(() -> service.postReversal(originalId, new PostTransactionReversalRequest(UUID.randomUUID().toString(), "Возврат транзакции")))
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
