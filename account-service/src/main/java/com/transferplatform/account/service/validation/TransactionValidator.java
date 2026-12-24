package com.transferplatform.account.service.validation;

import com.transferplatform.account.dto.PostingCommand;
import com.transferplatform.account.entity.Account;
import com.transferplatform.account.exception.BusinessException;
import com.transferplatform.account.exception.ErrorCode;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Currency;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Component
public class TransactionValidator {
    public void validateBalance(PostingCommand postingCommand) {
        if (postingCommand.lines().isEmpty()) {
            throw new BusinessException(ErrorCode.UNBALANCED_TRANSACTION, "Нет подходящих проводок");
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (PostingCommand.Line line : postingCommand.lines()) {
            if (line.amount() == null || line.amount().signum() <= 0) {
                throw new BusinessException(ErrorCode.INVALID_AMOUNT, "Некорректная сумма");
            }

            sum = switch (line.direction()) {
                case DEBIT -> sum.subtract(line.amount());
                case CREDIT -> sum.add(line.amount());
            };
        }
        if (sum.signum() != 0) {
            throw new BusinessException(ErrorCode.UNBALANCED_TRANSACTION, "Сумма не сходится");
        }
    }

    public void validateCurrency(Collection<Account> accounts) {
        if (accounts.stream().map(Account::getCurrency).collect(Collectors.toSet()).size() != 1) {
            throw new BusinessException(ErrorCode.CURRENCY_MISMATCH, "валюты счетов не равны");
        }
    }

    public void validatePrecision(PostingCommand command, Map<UUID, Account> accounts) {
        for (PostingCommand.Line line : command.lines()) {
            String currency = accounts.get(line.accountId()).getCurrency();
            int allowed = Currency.getInstance(currency).getDefaultFractionDigits();
            if (line.amount().stripTrailingZeros().scale() > allowed) {
                throw new BusinessException(ErrorCode.INVALID_AMOUNT_PRECISION, "Слишком много знаков после запятой");
            }
        }
    }
}