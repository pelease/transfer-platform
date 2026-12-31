package com.transferplatform.transfer.entity;

import com.transferplatform.transfer.entity.enums.TransferStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TransferTest {

    private static final Instant CREATED_AT = Instant.parse("2026-01-01T00:00:00Z");
    private static final Instant LATER = CREATED_AT.plusSeconds(10);
    private static final UUID HOLD_ID = UUID.randomUUID();

    @Test
    void create_startsInCreatedStatusAndIsReadyToProcess() {
        Transfer transfer = createTransfer();

        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.CREATED);
        assertThat(transfer.getAttempts()).isZero();
        assertThat(transfer.getNextAttemptAt()).isEqualTo(CREATED_AT);
        assertThat(transfer.getCreatedAt()).isEqualTo(CREATED_AT);
        assertThat(transfer.getUpdatedAt()).isEqualTo(CREATED_AT);
        assertThat(transfer.getFailureCode()).isNull();
        assertThat(transfer.getHoldTransactionId()).isNull();
    }

    @Test
    void successfulTransfer_goesThroughHoldToCompleted() {
        Transfer transfer = createTransfer();

        transfer.markFundsHeld(HOLD_ID, LATER);
        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.FUNDS_HELD);
        assertThat(transfer.getHoldTransactionId()).isEqualTo(HOLD_ID);

        transfer.complete(LATER);
        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.COMPLETED);
        assertThat(transfer.getFailureCode()).isNull();
    }

    @Test
    void reject_savesReason() {
        Transfer transfer = createTransfer();

        transfer.reject("INSUFFICIENT_FUNDS", LATER);

        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.REJECTED);
        assertThat(transfer.getFailureCode()).isEqualTo("INSUFFICIENT_FUNDS");
    }

    @Test
    void compensation_endsInRejectedAndKeepsReason() {
        Transfer transfer = createTransfer();
        transfer.markFundsHeld(HOLD_ID, LATER);

        transfer.startCompensation("ACCOUNT_NOT_ACTIVE", LATER);
        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.COMPENSATING);

        transfer.markRefunded(LATER);
        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.REJECTED);
        assertThat(transfer.getFailureCode()).isEqualTo("ACCOUNT_NOT_ACTIVE");
        assertThat(transfer.getHoldTransactionId()).isEqualTo(HOLD_ID);
    }

    @Test
    void statusChange_resetsAttemptsAndUpdatesTime() {
        Transfer transfer = createTransfer();
        ReflectionTestUtils.setField(transfer, "attempts", 3);

        transfer.markFundsHeld(HOLD_ID, LATER);

        assertThat(transfer.getAttempts()).isZero();
        assertThat(transfer.getNextAttemptAt()).isEqualTo(LATER);
        assertThat(transfer.getUpdatedAt()).isEqualTo(LATER);
        assertThat(transfer.getCreatedAt()).isEqualTo(CREATED_AT);
    }

    @ParameterizedTest
    @EnumSource(value = TransferStatus.class, names = "CREATED", mode = EnumSource.Mode.EXCLUDE)
    void markFundsHeld_fromOtherStatus_isForbidden(TransferStatus status) {
        assertForbidden(status, transfer -> transfer.markFundsHeld(HOLD_ID, LATER));
    }

    @ParameterizedTest
    @EnumSource(value = TransferStatus.class, names = "CREATED", mode = EnumSource.Mode.EXCLUDE)
    void reject_fromOtherStatus_isForbidden(TransferStatus status) {
        assertForbidden(status, transfer -> transfer.reject("INSUFFICIENT_FUNDS", LATER));
    }

    @ParameterizedTest
    @EnumSource(value = TransferStatus.class, names = "FUNDS_HELD", mode = EnumSource.Mode.EXCLUDE)
    void complete_fromOtherStatus_isForbidden(TransferStatus status) {
        assertForbidden(status, transfer -> transfer.complete(LATER));
    }

    @ParameterizedTest
    @EnumSource(value = TransferStatus.class, names = "FUNDS_HELD", mode = EnumSource.Mode.EXCLUDE)
    void startCompensation_fromOtherStatus_isForbidden(TransferStatus status) {
        assertForbidden(status, transfer -> transfer.startCompensation("ACCOUNT_NOT_ACTIVE", LATER));
    }

    @ParameterizedTest
    @EnumSource(value = TransferStatus.class, names = "COMPENSATING", mode = EnumSource.Mode.EXCLUDE)
    void markRefunded_fromOtherStatus_isForbidden(TransferStatus status) {
        assertForbidden(status, transfer -> transfer.markRefunded(LATER));
    }

    // Запрещённый переход не должен менять перевод
    private static void assertForbidden(TransferStatus status, Consumer<Transfer> action) {
        Transfer transfer = createTransfer();
        ReflectionTestUtils.setField(transfer, "status", status);

        assertThatThrownBy(() -> action.accept(transfer)).isInstanceOf(IllegalStateException.class);

        assertThat(transfer.getStatus()).isEqualTo(status);
        assertThat(transfer.getFailureCode()).isNull();
        assertThat(transfer.getHoldTransactionId()).isNull();
        assertThat(transfer.getUpdatedAt()).isEqualTo(CREATED_AT);
    }

    private static Transfer createTransfer() {
        return Transfer.create(UUID.randomUUID(), "key-1", UUID.randomUUID(), UUID.randomUUID(),
                new BigDecimal("100.50"), "RUB", "Перевод", CREATED_AT);
    }
}
