package com.transferplatform.account.service;

import com.transferplatform.account.config.SystemAccountsProperties;
import com.transferplatform.account.dto.PostingCommand;
import com.transferplatform.account.dto.PostingResult;
import com.transferplatform.account.entity.Account;
import com.transferplatform.account.entity.LedgerTransaction;
import com.transferplatform.account.entity.enums.LedgerEntryDirection;
import com.transferplatform.account.entity.enums.LedgerTransactionType;
import com.transferplatform.account.exception.BusinessException;
import com.transferplatform.account.exception.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DepositServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final UUID USER = UUID.randomUUID();
    private static final UUID ACCOUNT = UUID.randomUUID();
    private static final UUID SYSTEM_RUB = UUID.randomUUID();
    private static final UUID SYSTEM_USD = UUID.randomUUID();

    @Mock
    private AccountService accountService;
    @Mock
    private LedgerTransactionService ledgerTransactionService;

    private DepositService depositService;

    @BeforeEach
    void setUp() {
        depositService = new DepositService(accountService, ledgerTransactionService,
                new SystemAccountsProperties(Map.of("RUB", SYSTEM_RUB, "USD", SYSTEM_USD)));
    }

    @Test
    void deposit_debitsSystemAccountAndCreditsClient() {
        when(accountService.get(USER, ACCOUNT)).thenReturn(account("RUB"));

        depositService.deposit(USER, ACCOUNT, BigDecimal.TEN, "key-1");

        PostingCommand command = postedCommand();
        assertThat(command.transactionType()).isEqualTo(LedgerTransactionType.DEPOSIT);
        assertThat(command.lines()).containsExactlyInAnyOrder(
                new PostingCommand.Line(SYSTEM_RUB, LedgerEntryDirection.DEBIT, BigDecimal.TEN),
                new PostingCommand.Line(ACCOUNT, LedgerEntryDirection.CREDIT, BigDecimal.TEN));
    }

    @Test
    void deposit_usesSystemAccountOfClientCurrency() {
        when(accountService.get(USER, ACCOUNT)).thenReturn(account("USD"));

        depositService.deposit(USER, ACCOUNT, BigDecimal.TEN, "key-1");

        assertThat(postedCommand().lines())
                .contains(new PostingCommand.Line(SYSTEM_USD, LedgerEntryDirection.DEBIT, BigDecimal.TEN));
    }

    // id счёта в reference нужен, чтобы одинаковые ключи разных клиентов не конфликтовали
    @Test
    void deposit_referenceContainsAccountIdAndKey() {
        when(accountService.get(USER, ACCOUNT)).thenReturn(account("RUB"));

        depositService.deposit(USER, ACCOUNT, BigDecimal.TEN, "key-1");

        assertThat(postedCommand().reference()).isEqualTo("deposit:" + ACCOUNT + ":key-1");
    }

    @Test
    void deposit_returnsPostedTransaction() {
        LedgerTransaction transaction = LedgerTransaction.create(
                LedgerTransactionType.DEPOSIT, "ref-1", "Пополнение", NOW);
        PostingResult postingResult = new PostingResult(transaction, true);
        when(accountService.get(USER, ACCOUNT)).thenReturn(account("RUB"));
        when(ledgerTransactionService.post(any())).thenReturn(postingResult);

        assertThat(depositService.deposit(USER, ACCOUNT, BigDecimal.TEN, "key-1")).isSameAs(postingResult);
    }

    @Test
    void deposit_accountNotFound_doesNotPost() {
        when(accountService.get(USER, ACCOUNT))
                .thenThrow(new BusinessException(ErrorCode.ACCOUNT_NOT_FOUND, "Счёт не найден"));

        assertThatThrownBy(() -> depositService.deposit(USER, ACCOUNT, BigDecimal.TEN, "key-1"))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.ACCOUNT_NOT_FOUND));

        verifyNoInteractions(ledgerTransactionService);
    }

    private PostingCommand postedCommand() {
        ArgumentCaptor<PostingCommand> captor = ArgumentCaptor.forClass(PostingCommand.class);
        verify(ledgerTransactionService).post(captor.capture());
        return captor.getValue();
    }

    private static Account account(String currency) {
        Account account = Account.openClientAccount(USER, currency, NOW);
        ReflectionTestUtils.setField(account, "id", ACCOUNT);
        return account;
    }
}
