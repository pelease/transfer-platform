package com.transferplatform.account.entity;

import com.transferplatform.account.entity.enums.LedgerEntryDirection;
import com.transferplatform.account.entity.enums.LedgerTransactionType;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.UuidGenerator;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "ledger_transaction")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Immutable
public class LedgerTransaction {

    private LedgerTransaction(LedgerTransactionType type, String reference, UUID reversalOf, Instant createdAt, String description) {
        this.createdAt = createdAt;
        this.description = description;
        this.reversalOf = reversalOf;
        this.reference = reference;
        this.type = type;
    }

    @Id
    @Column(name = "id")
    @UuidGenerator
    private UUID id;

    @Column(name = "reference")
    private String reference;

    @Column(name = "type")
    @Enumerated(EnumType.STRING)
    private LedgerTransactionType type;

    @Column(name = "reversal_of")
    private UUID reversalOf;

    @Column(name = "description")
    private String description;

    @Column(name = "created_at")
    private Instant createdAt;

    @OneToMany(mappedBy = "transaction", cascade = CascadeType.PERSIST)
    private List<LedgerEntry> entries = new ArrayList<>();

    public static LedgerTransaction create(LedgerTransactionType type, String reference, String description, Instant now) {
        if (type == LedgerTransactionType.REVERSAL) {
            throw new IllegalArgumentException("Для сторно использовать createReversal");
        }
        return new LedgerTransaction(type, reference, null, now, description);
    }

    public static LedgerTransaction createReversal(LedgerTransaction original, String reference, String description, Instant now) {
        return new LedgerTransaction(LedgerTransactionType.REVERSAL, reference, original.getId(), now, description);
    }

    public List<LedgerEntry> getEntries() {
        return Collections.unmodifiableList(entries);
    }

    public void debit(Account account, BigDecimal amount) {
        if (type == LedgerTransactionType.REVERSAL) {
            account.debitForReversal(amount);
        } else {
            account.debit(amount);
        }
        entries.add(LedgerEntry.of(this, account, LedgerEntryDirection.DEBIT, amount));
    }

    public void credit(Account account, BigDecimal amount) {
        if (type == LedgerTransactionType.REVERSAL) {
            account.creditForReversal(amount);
        } else {
            account.credit(amount);
        }
        entries.add(LedgerEntry.of(this, account, LedgerEntryDirection.CREDIT, amount));
    }
}
