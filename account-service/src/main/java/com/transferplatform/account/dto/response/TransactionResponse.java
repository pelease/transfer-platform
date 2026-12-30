package com.transferplatform.account.dto.response;

import com.transferplatform.account.entity.enums.LedgerEntryDirection;
import com.transferplatform.account.entity.enums.LedgerTransactionType;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record TransactionResponse(UUID id, String reference, LedgerTransactionType type, UUID reversalOf,
                                  String description, Instant createdAt, List<Entry> entries) {

    public record Entry(UUID accountId, LedgerEntryDirection direction, String amount, String currency,
                        String balanceAfter) {
    }
}
