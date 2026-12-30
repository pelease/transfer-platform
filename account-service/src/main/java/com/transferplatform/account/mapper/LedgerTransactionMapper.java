package com.transferplatform.account.mapper;

import com.transferplatform.account.dto.PostingCommand;
import com.transferplatform.account.dto.request.PostTransactionRequest;
import com.transferplatform.account.dto.response.TransactionResponse;
import com.transferplatform.account.entity.LedgerEntry;
import com.transferplatform.account.entity.LedgerTransaction;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Currency;

@Mapper
public interface LedgerTransactionMapper {

    @Mapping(target = "transactionType", constant = "TRANSFER")
    PostingCommand toCommand(PostTransactionRequest request);

    TransactionResponse toResponse(LedgerTransaction ledgerTransaction);

    @Mapping(target = "amount", expression = "java(format(entry.getAmount(), entry.getCurrency()))")
    @Mapping(target = "balanceAfter", expression = "java(format(entry.getBalanceAfter(), entry.getCurrency()))")
    TransactionResponse.Entry toEntry(LedgerEntry entry);

    default String format(BigDecimal amount, String currency) {
        int digits = Currency.getInstance(currency).getDefaultFractionDigits();
        return amount.setScale(digits, RoundingMode.UNNECESSARY).toPlainString();
    }
}
