package com.transferplatform.account.service;

import com.transferplatform.account.config.SystemAccountsProperties;
import com.transferplatform.account.dto.PostingCommand;
import com.transferplatform.account.dto.PostingResult;
import com.transferplatform.account.entity.Account;
import com.transferplatform.account.entity.enums.LedgerEntryDirection;
import com.transferplatform.account.entity.enums.LedgerTransactionType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DepositService {
    private final AccountService accountService;
    private final LedgerTransactionService ledgerTransactionService;
    private final SystemAccountsProperties systemAccounts;

    public PostingResult deposit(UUID userId, UUID accountId, BigDecimal amount, String idempotencyKey) {
        Account account = accountService.get(userId, accountId);
        UUID systemAccountId = systemAccounts.externalDeposits().get(account.getCurrency());

        return ledgerTransactionService.post(new PostingCommand(
                "deposit:" + accountId + ":" + idempotencyKey,
                LedgerTransactionType.DEPOSIT,
                "Пополнение счета",
                List.of(
                        new PostingCommand.Line(systemAccountId, LedgerEntryDirection.DEBIT, amount),
                        new PostingCommand.Line(account.getId(), LedgerEntryDirection.CREDIT, amount)
                )
        ));
    }
}
