package com.projectx.projectx1.dto.request;

import com.projectx.projectx1.dto.PaymentMethod;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.util.UUID;

@Schema(description = "Payload for a Tenant to pay security deposit and initial/monthly rent")
public record CreatePaymentRequest(
        @NotNull(message = "Unit ID is required")
        UUID unitId,

        @DecimalMin(value = "0.00", message = "Deposit cannot be negative")
        BigDecimal depositAmount,

        @DecimalMin(value = "0.01", message = "Rent amount must be greater than zero")
        BigDecimal rentAmount,

        @NotNull(message = "Payment method is required")
        PaymentMethod paymentMethod,

        @Schema(description = "Required for non-MPESA payments. Leave blank for MPESA STK Push.", example = "BANK-REF-001")
        @Size(max = 100, message = "Transaction reference must not exceed 100 characters")
        String transactionReference,

        @Schema(description = "Required for MPESA STK Push in 2547... or 2541... format", example = "254714593171")
        @Pattern(regexp = "^254[17]\\d{8}$", message = "Phone number must be in format 2547XXXXXXXX or 2541XXXXXXXX")
        String phoneNumber
) {
        @AssertTrue(message = "phoneNumber is required when paymentMethod is MPESA")
        public boolean isPhoneNumberValidForMpesa() {
                if (paymentMethod == PaymentMethod.MPESA) {
                        return phoneNumber != null && !phoneNumber.isBlank();
                }
                return true;
        }

        @AssertTrue(message = "transactionReference is required for non-MPESA payments")
        public boolean isTransactionReferenceValid() {
                if (paymentMethod != null && paymentMethod != PaymentMethod.MPESA) {
                        return transactionReference != null && !transactionReference.isBlank();
                }
                return true;
        }
}