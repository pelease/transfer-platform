package com.transferplatform.account.service;

import com.transferplatform.account.entity.Account;
import com.transferplatform.account.exception.BusinessException;
import com.transferplatform.account.exception.ErrorCode;
import com.transferplatform.account.repository.AccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AccountService {
    private final AccountRepository accountRepository;
    private final Clock clock;

    @Transactional
    public Account open(UUID ownerId, String currency) {
        return accountRepository.save(Account.openClientAccount(ownerId,currency, clock.instant()));
    }

    @Transactional(readOnly = true)
    public Account get(UUID ownerId, UUID accountId) {
        return accountRepository.findByIdAndOwnerId(accountId, ownerId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ACCOUNT_NOT_FOUND, "Счет не найден"));
    }

    @Transactional(readOnly = true)
    public List<Account> getAccounts(UUID ownerId) {
        return accountRepository.findByOwnerIdOrderByCreatedAt(ownerId);
    }
}
