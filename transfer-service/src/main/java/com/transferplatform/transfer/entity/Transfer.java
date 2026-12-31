package com.transferplatform.transfer.entity;

import com.transferplatform.transfer.entity.enums.TransferStatus;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "transfer")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Transfer {

    private Transfer(UUID userId, String idempotencyKey, UUID fromAccountId, UUID toAccountId,
                     BigDecimal amount, String currency, String description, Instant now) {
        this.userId = userId;
        this.idempotencyKey = idempotencyKey;
        this.fromAccountId = fromAccountId;
        this.toAccountId = toAccountId;
        this.amount = amount;
        this.currency = currency;
        this.description = description;
        this.status = TransferStatus.CREATED;
        this.attempts = 0;
        this.nextAttemptAt = now;
        this.createdAt = now;
        this.updatedAt = now;
    }

    @Id
    @Column(name = "id")
    @UuidGenerator
    private UUID id;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "idempotency_key")
    private String idempotencyKey;

    @Column(name = "from_account_id")
    private UUID fromAccountId;

    @Column(name = "to_account_id")
    private UUID toAccountId;

    @Column(name = "amount")
    private BigDecimal amount;

    @Column(name = "currency")
    @JdbcTypeCode(SqlTypes.CHAR)
    private String currency;

    @Column(name = "description")
    private String description;

    @Column(name = "status")
    @Enumerated(EnumType.STRING)
    private TransferStatus status;

    @Column(name = "failure_code")
    private String failureCode;

    @Column(name = "hold_transaction_id")
    private UUID holdTransactionId;

    @Column(name = "attempts")
    private int attempts;

    @Column(name = "next_attempt_at")
    private Instant nextAttemptAt;

    @Version
    @Column(name = "version")
    private Long version;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    public static Transfer create(UUID userId, String idempotencyKey, UUID fromAccountId, UUID toAccountId,
                                  BigDecimal amount, String currency, String description, Instant now) {
        return new Transfer(userId, idempotencyKey, fromAccountId, toAccountId, amount, currency, description, now);
    }

    public void markFundsHeld(UUID holdTransactionId, Instant now) {
        Objects.requireNonNull(holdTransactionId, "holdTransactionId");
        changeStatus(TransferStatus.CREATED, TransferStatus.FUNDS_HELD, now);
        this.holdTransactionId = holdTransactionId;
    }

    public void complete(Instant now) {
        changeStatus(TransferStatus.FUNDS_HELD, TransferStatus.COMPLETED, now);
    }

    public void startCompensation(String failureCode, Instant now) {
        Objects.requireNonNull(failureCode, "failureCode");
        changeStatus(TransferStatus.FUNDS_HELD, TransferStatus.COMPENSATING, now);
        this.failureCode = failureCode;
    }

    public void reject(String failureCode, Instant now) {
        Objects.requireNonNull(failureCode, "failureCode");
        changeStatus(TransferStatus.CREATED, TransferStatus.REJECTED, now);
        this.failureCode = failureCode;
    }

    public void markRefunded(Instant now) {
        changeStatus(TransferStatus.COMPENSATING, TransferStatus.REJECTED, now);
    }

    private void changeStatus(TransferStatus expected, TransferStatus next, Instant now) {
        if (status != expected) {
            throw new IllegalStateException("Переход %s -> %s запрещён, перевод %s".formatted(status, next, id));
        }
        status = next;
        attempts = 0;
        nextAttemptAt = now;
        updatedAt = now;
    }
}
