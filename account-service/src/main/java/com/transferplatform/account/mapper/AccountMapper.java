package com.transferplatform.account.mapper;

import com.transferplatform.account.dto.response.AccountResponse;
import com.transferplatform.account.entity.Account;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.math.RoundingMode;
import java.util.Currency;
import java.util.List;

@Mapper
public interface AccountMapper {
    @Mapping(target = "balance", source = "account")
    AccountResponse toResponse(Account account);

    List<AccountResponse> toResponses(List<Account> accounts);

    default String formatBalance(Account account) {
        int digits = Currency.getInstance(account.getCurrency()).getDefaultFractionDigits();
        return account.getBalance().setScale(digits, RoundingMode.UNNECESSARY).toPlainString();
    }


}
