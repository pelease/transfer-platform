package com.transferplatform.account.entity;

import com.transferplatform.account.entity.enums.AccountType;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public class AccountFixtures {
    static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    static Account createClientAccount(String balance) {
        Account account = Account.openClientAccount(UUID.randomUUID(), "RUB", NOW);
        ReflectionTestUtils.setField(account, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(account, "balance", new BigDecimal(balance));
        return account;
    }

    static Account system() {
        Account account = createClientAccount("0");
        ReflectionTestUtils.setField(account, "type", AccountType.SYSTEM);
        return account;
    }
}
