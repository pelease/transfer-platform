package com.transferplatform.account.dto;

import com.transferplatform.account.entity.LedgerTransaction;

public record PostingResult(LedgerTransaction transaction, boolean created) {
}
