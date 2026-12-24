package com.transferplatform.account.mapper;

import com.transferplatform.account.dto.response.AccountResponse;
import com.transferplatform.account.entity.Account;
import com.transferplatform.account.entity.enums.AccountStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class AccountMapperTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    private final AccountMapper mapper = new AccountMapperImpl();

    @Test
    void toResponse_mapsAllFields() {
        AccountResponse response = mapper.toResponse(account("RUB"));

        assertThat(response.currency()).isEqualTo("RUB");
        assertThat(response.status()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(response.balance()).isEqualTo("0.00");
        assertThat(response.createdAt()).isEqualTo(NOW);
    }

    // из базы баланс приходит с 4 знаками, наружу отдаём столько, сколько есть у валюты
    @ParameterizedTest
    @CsvSource({"RUB, 10.5, 10.50", "RUB, 10.5000, 10.50", "JPY, 10.0000, 10", "KWD, 10.5, 10.500"})
    void toResponse_formatsBalanceWithCurrencyDigits(String currency, String balance, String expected) {
        Account account = account(currency);
        account.credit(new BigDecimal(balance));

        assertThat(mapper.toResponse(account).balance()).isEqualTo(expected);
    }

    @Test
    void toResponses_mapsEveryAccount() {
        List<AccountResponse> responses = mapper.toResponses(List.of(account("RUB"), account("USD")));

        assertThat(responses).extracting(AccountResponse::currency).containsExactly("RUB", "USD");
    }

    private static Account account(String currency) {
        return Account.openClientAccount(UUID.randomUUID(), currency, NOW);
    }
}
