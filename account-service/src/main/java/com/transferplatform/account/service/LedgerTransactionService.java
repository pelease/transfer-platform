package com.transferplatform.account.service;

import com.transferplatform.account.dto.PostingCommand;
import com.transferplatform.account.dto.PostingResult;
import com.transferplatform.account.dto.request.PostTransactionReversalRequest;
import com.transferplatform.account.entity.Account;
import com.transferplatform.account.entity.LedgerEntry;
import com.transferplatform.account.entity.LedgerTransaction;
import com.transferplatform.account.entity.enums.LedgerEntryDirection;
import com.transferplatform.account.entity.enums.LedgerTransactionType;
import com.transferplatform.account.exception.BusinessException;
import com.transferplatform.account.exception.ErrorCode;
import com.transferplatform.account.repository.AccountRepository;
import com.transferplatform.account.repository.LedgerTransactionRepository;
import com.transferplatform.account.service.validation.TransactionValidator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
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
    public PostingResult post(PostingCommand postingCommand) {
        validator.validateBalance(postingCommand);
        Map<UUID, Account> accounts = lockAccounts(postingCommand);
        validator.validateCurrency(accounts.values());
        validator.validatePrecision(postingCommand, accounts);

        PostingResult tx = checkTransactionByReference(postingCommand);
        if (tx != null) return tx;

        LedgerTransaction ledgerTransaction = LedgerTransaction.create(postingCommand.transactionType(), postingCommand.reference(), postingCommand.description(), clock.instant());
        createLedgerEntries(postingCommand, accounts, ledgerTransaction);

        return new PostingResult(ledgerTransactionRepository.save(ledgerTransaction), true);
    }

    @Transactional
    public PostingResult postReversal(UUID originalId, PostTransactionReversalRequest request) {
        LedgerTransaction ltxOriginal = getById(originalId);
        if (ltxOriginal.getType() == LedgerTransactionType.REVERSAL) {
            throw new BusinessException(ErrorCode.REVERSAL_NOT_ALLOWED, "Сторно нельзя отменить");
        }

        List<PostingCommand.Line> lines = new ArrayList<>();
        for (LedgerEntry entry : ltxOriginal.getEntries()) {
            LedgerEntryDirection direction = entry.getDirection() == LedgerEntryDirection.CREDIT ? LedgerEntryDirection.DEBIT : LedgerEntryDirection.CREDIT;
            lines.add(new PostingCommand.Line(entry.getAccountId(), direction, entry.getAmount()));
        }
        PostingCommand postingCommand = new PostingCommand(request.reference(), LedgerTransactionType.REVERSAL, request.description(), lines);

        Map<UUID, Account> accounts = lockAccounts(postingCommand);
        PostingResult postingResult = checkTransactionByReference(postingCommand);
        if (postingResult != null) {
            if (!originalId.equals(postingResult.transaction().getReversalOf())) {
                throw new BusinessException(ErrorCode.REFERENCE_CONFLICT, "Данные запроса изменились");
            }
            return postingResult;
        }

        if (ledgerTransactionRepository.existsByReversalOf(originalId)) {
            throw new BusinessException(ErrorCode.ALREADY_REVERSED, "Транзакция уже отменена");
        }

        LedgerTransaction ledgerTransaction = LedgerTransaction.createReversal(ltxOriginal, request.reference(), request.description(), clock.instant());
        createLedgerEntries(postingCommand, accounts, ledgerTransaction);

        return new PostingResult(ledgerTransactionRepository.save(ledgerTransaction), true);
    }

    @Transactional(readOnly = true)
    public LedgerTransaction getById(UUID id) {
        return ledgerTransactionRepository.findById(id).orElseThrow(this::transactionNotFound);
    }

    @Transactional(readOnly = true)
    public LedgerTransaction getByReference(String reference) {
        return ledgerTransactionRepository.findLedgerTransactionByReference(reference)
                .orElseThrow(this::transactionNotFound);
    }

    private void createLedgerEntries(PostingCommand postingCommand, Map<UUID, Account> accounts, LedgerTransaction ledgerTransaction) {
        postingCommand.lines().forEach(
                line -> {
                    switch (line.direction()) {
                        case DEBIT -> ledgerTransaction.debit(accounts.get(line.accountId()), line.amount());
                        case CREDIT -> ledgerTransaction.credit(accounts.get(line.accountId()), line.amount());
                    }
                }
        );
    }

    private PostingResult checkTransactionByReference(PostingCommand postingCommand) {
        Optional<LedgerTransaction> referenceTx = ledgerTransactionRepository.findLedgerTransactionByReference(postingCommand.reference());
        if (referenceTx.isPresent()) {
            var tx = referenceTx.get();
            if (isSameCommand(tx, postingCommand)) {
                return new PostingResult(tx, false);
            }
            throw new BusinessException(ErrorCode.REFERENCE_CONFLICT, "Данные запроса изменились");
        }
        return null;
    }

    private BusinessException transactionNotFound() {
        return new BusinessException(ErrorCode.TRANSACTION_NOT_FOUND, "Транзакция не найдена");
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
