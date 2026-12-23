//package com.projectx.projectx1.dto.response;
//
//import com.projectx.projectx1.dto.PaymentMethod;
//import com.projectx.projectx1.dto.PaymentStatus;
//import com.projectx.projectx1.dto.entity.entity.PaymentAttempt;
//
//import java.math.BigDecimal;
//import java.time.Instant;
//import java.util.UUID;
//
//public record PaymentResponse(
//        UUID id,
//        UUID unitId,
//        String unitNumber,
//        UUID propertyId,
//        String propertyName,
//        UUID tenantId,
//        String tenantName,
//        BigDecimal depositPaid,
//        BigDecimal rentPaid,
//        BigDecimal totalAmount,
//        PaymentMethod paymentMethod,
//        PaymentStatus status,
//        String transactionReference,
//        Instant paidAt,
//        Instant createdAt
//) {
//    public static PaymentResponse from(PaymentAttempt p) {
//        var unit = p.getUnit();
//        var property = unit.getProperty();
//        return new PaymentResponse(
//                p.getId(),
//                unit.getId(),
//                unit.getUnitNumber(),
//                property.getId(),
//                property.getName(),
//                p.getTenant().getId(),
//                p.getTenant().getFullName(),
//                p.getDepositPaid(),
//                p.getRentPaid(),
//                p.getTotalAmount(),
//                p.getPaymentMethod(),
//                p.getStatus(),
//                p.getTransactionReference(),
//                p.getPaidAt(),
//                p.getCreatedAt()
//        );
//    }
//}