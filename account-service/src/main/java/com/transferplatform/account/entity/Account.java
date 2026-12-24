package com.transferplatform.account.entity;

import com.transferplatform.account.entity.enums.AccountStatus;
import com.transferplatform.account.entity.enums.AccountType;
import com.transferplatform.account.exception.BusinessException;
import com.transferplatform.account.exception.ErrorCode;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "account")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Account {
    private Account(UUID ownerId, String currency, Instant now) {
        this.ownerId = ownerId;
        this.currency = currency;
        this.type = AccountType.CLIENT;
        this.status = AccountStatus.ACTIVE;
        this.balance = BigDecimal.ZERO;
        this.createdAt = now;
    }

    @Id
    @Column(name = "id")
    @UuidGenerator
    private UUID id;

    @Column(name = "owner_id")
    private UUID ownerId;

    @Column(name = "type")
    @Enumerated(EnumType.STRING)
    private AccountType type;

    @Column(name = "currency")
    @JdbcTypeCode(SqlTypes.CHAR)
    private String currency;

    @Column(name = "status")
    @Enumerated(EnumType.STRING)
    private AccountStatus status;

    @Column(name = "balance")
    private BigDecimal balance;

    @Version
    @Column(name = "version")
    private Long version;

    @Column(name = "created_at")
    private Instant createdAt;

    public void debit(BigDecimal amount) {
        if (checkStatus() && checkAmount(amount)) {
            BigDecimal newBalance = balance.subtract(amount);
            if (newBalance.signum() < 0 && type == AccountType.CLIENT) {
                throw new BusinessException(ErrorCode.INSUFFICIENT_FUNDS, "Недостаточно средств");
            }
            balance = newBalance;
        }
    }

    public void credit(BigDecimal amount) {
        if (checkStatus() && checkAmount(amount)) {
            balance = balance.add(amount);
        }
    }

    public void block() {
        if (status != AccountStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.ACCOUNT_NOT_ACTIVE, "Счет не активный");
        }
        status = AccountStatus.BLOCKED;
    }

    public void unblock() {
        if (status != AccountStatus.BLOCKED) {
            throw new BusinessException(ErrorCode.ACCOUNT_NOT_BLOCKED, "Счет не заблокирован");
        }
        status = AccountStatus.ACTIVE;
    }

    public void close() {
        if (BigDecimal.ZERO.compareTo(balance) != 0) {
            throw new BusinessException(ErrorCode.ACCOUNT_HAS_BALANCE, "Баланс не пустой");
        } else if (status != AccountStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.ACCOUNT_NOT_ACTIVE, "Счет не активный");
        }
        status = AccountStatus.CLOSED;
    }

    public static Account openClientAccount(UUID ownerId, String currency, Instant now) {
        return new Account(ownerId, currency, now);
    }

    private boolean checkStatus() {
        if (AccountStatus.ACTIVE != status) {
            throw new BusinessException(ErrorCode.ACCOUNT_NOT_ACTIVE, "Счет не активный");
        }
        return true;
    }

    private boolean checkAmount(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw new BusinessException(ErrorCode.INVALID_AMOUNT, "Некорректная сумма");
        }
        return true;
    }
}
