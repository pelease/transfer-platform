package com.transferplatform.account.service;

import com.transferplatform.account.dto.PostingCommand;
import com.transferplatform.account.entity.Account;
import com.transferplatform.account.entity.LedgerTransaction;
import com.transferplatform.account.exception.BusinessException;
import com.transferplatform.account.exception.ErrorCode;
import com.transferplatform.account.repository.AccountRepository;
import com.transferplatform.account.repository.LedgerTransactionRepository;
import com.transferplatform.account.service.validation.TransactionValidator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class LedgerTransactionService {
    private final TransactionValidator validator;
    private final Clock clock;
    private final AccountRepository accountRepository;
    private final LedgerTransactionRepository ledgerTransactionRepository;

    @Transactional
    public LedgerTransaction post(PostingCommand postingCommand) {
        validator.validateBalance(postingCommand);
        Map<UUID, Account> accounts = lockAccounts(postingCommand);
        validator.validateCurrency(accounts.values());
        validator.validatePrecision(postingCommand, accounts);

        Optional<LedgerTransaction> referenceTx = ledgerTransactionRepository.findLedgerTransactionByReference(postingCommand.reference());
        if (referenceTx.isPresent()) {
            var tx = referenceTx.get();
            if (isSameCommand(tx, postingCommand)) {
                 return tx;
            }
            throw new BusinessException(ErrorCode.REFERENCE_CONFLICT, "Данные запроса изменились");
        }

        LedgerTransaction ledgerTransaction = LedgerTransaction.create(postingCommand.transactionType(), postingCommand.reference(), postingCommand.description(), clock.instant());
        postingCommand.lines().forEach(
                line -> {
                    switch (line.direction()) {
                        case DEBIT -> ledgerTransaction.debit(accounts.get(line.accountId()), line.amount());
                        case CREDIT -> ledgerTransaction.credit(accounts.get(line.accountId()), line.amount());
                    }
                }
        );

        return ledgerTransactionRepository.save(ledgerTransaction);
    }

    private Map<UUID, Account> lockAccounts(PostingCommand postingCommand) {
        Set<UUID> ids = postingCommand.lines().stream().map(PostingCommand.Line::accountId).collect(Collectors.toSet());
        List<Account> accounts = accountRepository.findAllByIdForUpdate(ids);
        if (accounts.size() != ids.size()) {
            throw new BusinessException(ErrorCode.ACCOUNT_NOT_FOUND, "Счет не найден");
        }
        return accounts.stream().collect(Collectors.toMap(Account::getId, Function.identity()));
    }

    private boolean isSameCommand(LedgerTransaction tx, PostingCommand postingCommand) {
        Stream<PostingCommand.Line> saved = tx.getEntries().stream()
                .map(e -> new PostingCommand.Line(e.getAccountId(), e.getDirection(), e.getAmount()));
        return tx.getType() == postingCommand.transactionType()
                && countLines(saved).equals(countLines(postingCommand.lines().stream()));
    }

    private Map<PostingCommand.Line, Long> countLines(Stream<PostingCommand.Line> lines) {
        return lines
                .map(l -> new PostingCommand.Line(l.accountId(), l.direction(), l.amount().stripTrailingZeros()))
                .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
    }
}
