package com.transferplatform.account.service.validation;

import com.transferplatform.account.dto.PostingCommand;
import com.transferplatform.account.entity.Account;
import com.transferplatform.account.entity.enums.LedgerEntryDirection;
import com.transferplatform.account.entity.enums.LedgerTransactionType;
import com.transferplatform.account.exception.BusinessException;
import com.transferplatform.account.exception.ErrorCode;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.transferplatform.account.entity.enums.LedgerEntryDirection.CREDIT;
import static com.transferplatform.account.entity.enums.LedgerEntryDirection.DEBIT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TransactionValidatorTest {

    private static final UUID FROM = UUID.randomUUID();
    private static final UUID TO = UUID.randomUUID();
    private static final UUID FEE = UUID.randomUUID();

    private final TransactionValidator validator = new TransactionValidator();

    @Test
    void validateBalance_debitEqualsCredit_isAccepted() {
        PostingCommand command = command(line(FROM, DEBIT, "100"), line(TO, CREDIT, "100.00"));

        assertThatCode(() -> validator.validateBalance(command)).doesNotThrowAnyException();
    }

    @Test
    void validateBalance_severalCreditsMatchDebit_isAccepted() {
        PostingCommand command = command(
                line(FROM, DEBIT, "91"), line(TO, CREDIT, "90"), line(FEE, CREDIT, "1"));

        assertThatCode(() -> validator.validateBalance(command)).doesNotThrowAnyException();
    }

    @Test
    void validateBalance_noLines_isRejected() {
        assertError(() -> validator.validateBalance(command()), ErrorCode.UNBALANCED_TRANSACTION);
    }

    @ParameterizedTest
    @CsvSource({"100, 99.99", "99.99, 100"})
    void validateBalance_debitNotEqualToCredit_isRejected(String debit, String credit) {
        PostingCommand command = command(line(FROM, DEBIT, debit), line(TO, CREDIT, credit));

        assertError(() -> validator.validateBalance(command), ErrorCode.UNBALANCED_TRANSACTION);
    }

    // обе строки с одинаковой суммой: дебет равен кредиту, отклонить должна именно проверка суммы
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"0", "0.00", "-70"})
    void validateBalance_notPositiveAmount_isRejected(String amount) {
        PostingCommand command = command(line(FROM, DEBIT, amount), line(TO, CREDIT, amount));

        assertError(() -> validator.validateBalance(command), ErrorCode.INVALID_AMOUNT);
    }

    @Test
    void validateCurrency_sameCurrency_isAccepted() {
        List<Account> accounts = List.of(account("RUB"), account("RUB"));

        assertThatCode(() -> validator.validateCurrency(accounts)).doesNotThrowAnyException();
    }

    @Test
    void validateCurrency_differentCurrencies_isRejected() {
        List<Account> accounts = List.of(account("RUB"), account("USD"));

        assertError(() -> validator.validateCurrency(accounts), ErrorCode.CURRENCY_MISMATCH);
    }

    // у рубля 2 знака после запятой, у иены 0, у кувейтского динара 3; нули в конце не считаются
    @ParameterizedTest
    @CsvSource({"RUB, 10", "RUB, 10.01", "RUB, 10.0100", "JPY, 10", "JPY, 10.00", "KWD, 10.001"})
    void validatePrecision_allowedForCurrency_isAccepted(String currency, String amount) {
        PostingCommand command = command(line(FROM, DEBIT, amount), line(TO, CREDIT, amount));

        assertThatCode(() -> validator.validatePrecision(command, accounts(currency)))
                .doesNotThrowAnyException();
    }

    @ParameterizedTest
    @CsvSource({"RUB, 10.001", "JPY, 10.1", "KWD, 10.0001"})
    void validatePrecision_tooManyDigits_isRejected(String currency, String amount) {
        PostingCommand command = command(line(FROM, DEBIT, amount), line(TO, CREDIT, amount));

        assertError(() -> validator.validatePrecision(command, accounts(currency)),
                ErrorCode.INVALID_AMOUNT_PRECISION);
    }

    private static PostingCommand command(PostingCommand.Line... lines) {
        return new PostingCommand("ref-1", LedgerTransactionType.TRANSFER, "Перевод", List.of(lines));
    }

    private static PostingCommand.Line line(UUID accountId, LedgerEntryDirection direction, String amount) {
        return new PostingCommand.Line(accountId, direction, amount == null ? null : new BigDecimal(amount));
    }

    private static Account account(String currency) {
        return Account.openClientAccount(UUID.randomUUID(), currency, Instant.parse("2026-01-01T00:00:00Z"));
    }

    private static Map<UUID, Account> accounts(String currency) {
        return Map.of(FROM, account(currency), TO, account(currency));
    }

    private static void assertError(ThrowingCallable action, ErrorCode expected) {
        assertThatThrownBy(action)
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }
}
