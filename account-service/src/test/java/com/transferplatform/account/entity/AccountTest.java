package com.transferplatform.account.entity;

import com.transferplatform.account.entity.enums.AccountStatus;
import com.transferplatform.account.exception.BusinessException;
import com.transferplatform.account.exception.ErrorCode;
import org.assertj.core.api.ThrowableAssert;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;

import static com.transferplatform.account.entity.AccountFixtures.createClientAccount;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;

public class AccountTest {
    @Test
    public void debit_decreaseBalance() {
        Account account = createClientAccount("100.00");
        account.debit(new BigDecimal("70"));
        assertThat(account.getBalance()).isEqualByComparingTo(new BigDecimal("30.00"));
    }

    @Test
    public void debit_moreThanBalance_isRejected() {
        Account account = createClientAccount("100.00");
        assertError(() -> account.debit(new BigDecimal("110")), ErrorCode.INSUFFICIENT_FUNDS);
        assertEquals(new BigDecimal("100.00"), account.getBalance());
    }

    @Test
    public void debit_equalsBalance() {
        Account account = createClientAccount("100.00");
        account.debit(new BigDecimal("100.0000"));
        assertThat(account.getBalance()).isEqualByComparingTo(new BigDecimal("00.00"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "0.00", "-70"})
    public void debit_invalidAmount(String amount) {
        Account account = createClientAccount("100.00");
        assertError(() -> account.debit(new BigDecimal(amount)), ErrorCode.INVALID_AMOUNT);
    }

    @Test
    public void debit_invalidStatus() {
        Account account = createClientAccount("100.00");
        ReflectionTestUtils.setField(account, "status", AccountStatus.BLOCKED);
        assertError(() -> account.debit(new BigDecimal("70")), ErrorCode.ACCOUNT_NOT_ACTIVE);
    }

    @Test
    public void credit_increaseBalance() {
        Account account = createClientAccount("100.00");
        account.credit(new BigDecimal("70"));
        assertThat(account.getBalance()).isEqualByComparingTo(new BigDecimal("170.00"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "0.00", "-70"})
    public void credit_invalidAmount(String amount) {
        Account account = createClientAccount("100.00");
        assertError(() -> account.credit(new BigDecimal(amount)), ErrorCode.INVALID_AMOUNT);
    }

    @Test
    public void credit_invalidStatus() {
        Account account = createClientAccount("100.00");
        ReflectionTestUtils.setField(account, "status", AccountStatus.BLOCKED);
        assertError(() -> account.credit(new BigDecimal("70")), ErrorCode.ACCOUNT_NOT_ACTIVE);
    }


    @Test
    public void block_validStatus() {
        Account account = createClientAccount("100.00");
        account.block();
        assertEquals(AccountStatus.BLOCKED, account.getStatus());
    }

    @Test
    public void block_invalidStatus() {
        Account account = createClientAccount("100.00");
        ReflectionTestUtils.setField(account, "status", AccountStatus.BLOCKED);
        assertError(account::block, ErrorCode.ACCOUNT_NOT_ACTIVE);
    }

    @Test
    public void unblock_invalidStatus() {
        Account account = createClientAccount("100.00");
        assertError(account::unblock, ErrorCode.ACCOUNT_NOT_BLOCKED);
    }

    @Test
    public void unblock_validStatus() {
        Account account = createClientAccount("100.00");
        ReflectionTestUtils.setField(account, "status", AccountStatus.BLOCKED);
        account.unblock();
        assertEquals(AccountStatus.ACTIVE, account.getStatus());
    }

    @Test
    public void close_validStatusAndBalance() {
        Account account = createClientAccount("00.00");
        account.close();
        assertEquals(AccountStatus.CLOSED, account.getStatus());
    }

    @Test
    public void close_invalidStatus() {
        Account account = createClientAccount("0.00");
        ReflectionTestUtils.setField(account, "status", AccountStatus.CLOSED);
        assertError(account::close, ErrorCode.ACCOUNT_NOT_ACTIVE);
    }

    @Test
    public void close_invalidBalance() {
        Account account = createClientAccount("20.00");
        assertError(account::close, ErrorCode.ACCOUNT_HAS_BALANCE);
    }

    @Test
    public void debitForReversal_blockedAccount_isAllowed() {
        Account account = createClientAccount("100.00");
        account.block();
        account.debitForReversal(new BigDecimal("70"));
        assertThat(account.getBalance()).isEqualByComparingTo("30");
        assertEquals(AccountStatus.BLOCKED, account.getStatus());
    }

    @Test
    public void creditForReversal_blockedAccount_isAllowed() {
        Account account = createClientAccount("100.00");
        account.block();
        account.creditForReversal(new BigDecimal("70"));
        assertThat(account.getBalance()).isEqualByComparingTo("170");
        assertEquals(AccountStatus.BLOCKED, account.getStatus());
    }

    @Test
    public void reversal_closedAccount_isRejected() {
        Account account = createClientAccount("0.00");
        account.close();
        assertError(() -> account.debitForReversal(new BigDecimal("70")), ErrorCode.ACCOUNT_NOT_ACTIVE);
        assertError(() -> account.creditForReversal(new BigDecimal("70")), ErrorCode.ACCOUNT_NOT_ACTIVE);
    }

    @Test
    public void debitForReversal_moreThanBalance_isRejected() {
        Account account = createClientAccount("100.00");
        assertError(() -> account.debitForReversal(new BigDecimal("100.01")), ErrorCode.INSUFFICIENT_FUNDS);
        assertThat(account.getBalance()).isEqualByComparingTo("100");
    }

    static void assertError(ThrowableAssert.ThrowingCallable action, ErrorCode errorCode) {
        assertThatThrownBy(action).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(errorCode)
        );
    }
}
