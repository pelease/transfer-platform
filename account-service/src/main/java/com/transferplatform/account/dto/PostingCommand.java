package com.transferplatform.account.dto;

import com.transferplatform.account.entity.enums.LedgerEntryDirection;
import com.transferplatform.account.entity.enums.LedgerTransactionType;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record PostingCommand(String reference, LedgerTransactionType transactionType, String description, List<Line> lines) {
    public record Line(UUID accountId, LedgerEntryDirection direction, BigDecimal amount) {
    }
}
