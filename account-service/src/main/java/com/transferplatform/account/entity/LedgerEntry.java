package com.transferplatform.account.entity;

import com.transferplatform.account.entity.enums.LedgerEntryDirection;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "ledger_entry")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Immutable
public class LedgerEntry {

    private LedgerEntry(LedgerTransaction transaction, Account account, LedgerEntryDirection direction, BigDecimal amount) {
        this.transaction = transaction;
        this.accountId = account.getId();
        this.direction = direction;
        this.amount = amount;
        this.currency = account.getCurrency();
        this.balanceAfter = account.getBalance();
        this.createdAt = transaction.getCreatedAt();
    }

    @Id
    @Column(name = "id")
    @UuidGenerator
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "transaction_id", nullable = false, updatable = false)
    private LedgerTransaction transaction;

    @Column(name = "account_id")
    private UUID accountId;

    @Column(name = "direction")
    @Enumerated(EnumType.STRING)
    private LedgerEntryDirection direction;

    @Column(name = "amount")
    private BigDecimal amount;

    @Column(name = "currency")
    @JdbcTypeCode(SqlTypes.CHAR)
    private String currency;

    @Column(name = "balance_after")
    private BigDecimal balanceAfter;

    @Column(name = "created_at")
    private Instant createdAt;

    static LedgerEntry of(LedgerTransaction transaction, Account account, LedgerEntryDirection direction, BigDecimal amount) {
        return new LedgerEntry(transaction, account, direction, amount);
    }
}
