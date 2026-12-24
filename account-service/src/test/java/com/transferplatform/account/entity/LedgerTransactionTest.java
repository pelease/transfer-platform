package com.transferplatform.account.entity;

import com.transferplatform.account.entity.enums.LedgerTransactionType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static com.transferplatform.account.entity.AccountFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

public class LedgerTransactionTest {
    @Test
    public void create_withReversalType_error() {
        assertThatThrownBy(() ->
                LedgerTransaction.create(LedgerTransactionType.REVERSAL, "ref-1", "Пополнение", NOW)
        ).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    public void checkUnmodifiedList() {
        LedgerTransaction ltx = LedgerTransaction.create(LedgerTransactionType.DEPOSIT, "ref-1", "Пополнение", NOW);
        assertThatThrownBy(() ->
                ltx.getEntries().clear()
        ).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    public void deposit_createTwoEntitiesWithBalanceAfter() {
        Account system = system();
        Account client = createClientAccount("100");
        LedgerTransaction ltx = LedgerTransaction.create(LedgerTransactionType.DEPOSIT, "ref-1", "Пополнение", NOW);
        ltx.debit(system, new BigDecimal("50"));
        ltx.credit(client, new BigDecimal("50"));
        assertThat(ltx.getEntries()).hasSize(2);
        assertThat(ltx.getEntries().getFirst().getBalanceAfter()).isEqualByComparingTo(new BigDecimal("-50"));
        assertThat(ltx.getEntries().getLast().getBalanceAfter()).isEqualByComparingTo(new BigDecimal("150"));
    }
}
