package com.projectx.projectx1.service;

import com.itextpdf.io.font.constants.StandardFonts;
import com.itextpdf.kernel.colors.Color;
import com.itextpdf.kernel.colors.DeviceRgb;
import com.itextpdf.kernel.font.PdfFont;
import com.itextpdf.kernel.font.PdfFontFactory;
import com.itextpdf.kernel.geom.PageSize;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfWriter;
import com.itextpdf.layout.Document;
import com.itextpdf.layout.borders.Border;
import com.itextpdf.layout.borders.SolidBorder;
import com.itextpdf.layout.element.Cell;
import com.itextpdf.layout.element.Paragraph;
import com.itextpdf.layout.element.Table;
import com.itextpdf.layout.properties.TextAlignment;
import com.itextpdf.layout.properties.UnitValue;
import com.itextpdf.layout.properties.VerticalAlignment;
import com.projectx.projectx1.dto.entity.entity.Receipt;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Instant;
import java.time.Year;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Generates an official A4 PDF payment receipt using iText PDF.
 */
@Component
public class ReceiptPdfGenerator {

    private static final Color SLATE_900 = new DeviceRgb(15, 23, 42);
    private static final Color SLATE_600 = new DeviceRgb(71, 85, 105);
    private static final Color SLATE_300 = new DeviceRgb(203, 213, 225);
    private static final Color SLATE_200 = new DeviceRgb(226, 232, 240);
    private static final Color SLATE_100 = new DeviceRgb(241, 245, 249);
    private static final Color SLATE_50 = new DeviceRgb(248, 250, 252);
    private static final Color GREEN_700 = new DeviceRgb(21, 128, 61);
    private static final Color GREEN_600 = new DeviceRgb(22, 163, 74);
    private static final Color GREEN_50 = new DeviceRgb(240, 253, 244);
    private static final Color WHITE = new DeviceRgb(255, 255, 255);

    private static final ZoneId NAIROBI_ZONE = ZoneId.of("Africa/Nairobi");
    private static final DateTimeFormatter EAT_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss 'EAT'").withZone(NAIROBI_ZONE);
    private static final DateTimeFormatter UTC_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss 'UTC'").withZone(ZoneOffset.UTC);

    public byte[] generate(Receipt receipt) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PdfWriter writer = new PdfWriter(out);
            try (PdfDocument pdfDoc = new PdfDocument(writer);
                 Document document = new Document(pdfDoc, PageSize.A4)) {

                document.setMargins(24f, 36f, 24f, 36f);

                PdfFont regular = PdfFontFactory.createFont(StandardFonts.HELVETICA);
                PdfFont bold = PdfFontFactory.createFont(StandardFonts.HELVETICA_BOLD);
                document.setFont(regular);

                document.add(buildHeader(bold, regular));
                document.add(buildTitleBlock(receipt, bold, regular));
                document.add(buildAmountHighlight(receipt, bold));
                document.add(buildPayerAndPropertyTable(receipt, bold, regular));
                document.add(buildTransactionTable(receipt, bold, regular));
                document.add(buildVerificationNotice(receipt, bold, regular));
                document.add(buildFooter(regular));
            }
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to generate PDF receipt for " + receipt.getReceiptNumber(), ex);
        }
    }

    public static String formatAmount(long amountMinor, String currency) {
        String code = StringUtils.hasText(currency) ? currency.trim().toUpperCase(Locale.ROOT) : "KES";
        BigDecimal major = BigDecimal.valueOf(amountMinor, 2);
        DecimalFormatSymbols symbols = DecimalFormatSymbols.getInstance(Locale.ROOT);
        DecimalFormat formatter = new DecimalFormat("#,##0.00", symbols);
        return code + " " + formatter.format(major);
    }

    public static String formatTimestampEat(Instant instant) {
        return instant == null ? "N/A" : EAT_FORMAT.format(instant);
    }

    public static String formatTimestampUtc(Instant instant) {
        return instant == null ? "N/A" : UTC_FORMAT.format(instant);
    }

    private Table buildHeader(PdfFont bold, PdfFont regular) {
        Table header = new Table(UnitValue.createPercentArray(new float[]{78f, 22f}))
                .useAllAvailableWidth()
                .setBackgroundColor(SLATE_900)
                .setMarginBottom(12f);

        Cell brandCell = new Cell()
                .setBorder(Border.NO_BORDER)
                .setPadding(14f)
                .add(new Paragraph("PROJECT X")
                        .setFont(bold)
                        .setFontSize(20f)
                        .setFontColor(WHITE)
                        .setCharacterSpacing(1.5f)
                        .setMargin(0f))
                .add(new Paragraph("Property & Tenancy Management  |  Official Payment Receipt")
                        .setFont(regular)
                        .setFontSize(9f)
                        .setFontColor(SLATE_300)
                        .setMarginTop(3f)
                        .setMarginBottom(0f));

        Cell badgeCell = new Cell()
                .setBorder(Border.NO_BORDER)
                .setPadding(14f)
                .setVerticalAlignment(VerticalAlignment.MIDDLE)
                .setTextAlignment(TextAlignment.RIGHT)
                .add(new Paragraph("PAID")
                        .setFont(bold)
                        .setFontSize(11f)
                        .setFontColor(WHITE)
                        .setBackgroundColor(GREEN_600)
                        .setPaddingTop(6f)
                        .setPaddingBottom(6f)
                        .setPaddingLeft(16f)
                        .setPaddingRight(16f)
                        .setTextAlignment(TextAlignment.CENTER)
                        .setMargin(0f));

        header.addCell(brandCell);
        header.addCell(badgeCell);
        return header;
    }

    private Paragraph buildTitleBlock(Receipt r, PdfFont bold, PdfFont regular) {
        return new Paragraph()
                .setMarginTop(0f)
                .setMarginBottom(8f)
                .add(new com.itextpdf.layout.element.Text("PAYMENT RECEIPT\n")
                        .setFont(bold)
                        .setFontSize(14f)
                        .setFontColor(SLATE_900))
                .add(new com.itextpdf.layout.element.Text("Receipt No: " + safeOrNA(r.getReceiptNumber()))
                        .setFont(regular)
                        .setFontSize(9.5f)
                        .setFontColor(SLATE_600));
    }

    private Table buildAmountHighlight(Receipt r, PdfFont bold) {
        Table box = new Table(UnitValue.createPercentArray(new float[]{52f, 48f}))
                .useAllAvailableWidth()
                .setBackgroundColor(GREEN_50)
                .setBorder(new SolidBorder(GREEN_600, 1.2f))
                .setMarginBottom(12f);

        Cell amountCell = new Cell()
                .setBorder(Border.NO_BORDER)
                .setPadding(10f)
                .add(new Paragraph("AMOUNT PAID")
                        .setFont(bold)
                        .setFontSize(8.5f)
                        .setFontColor(GREEN_700)
                        .setMargin(0f))
                .add(new Paragraph(formatAmount(r.getAmountMinor(), r.getCurrency()))
                        .setFont(bold)
                        .setFontSize(18f)
                        .setFontColor(SLATE_900)
                        .setMarginTop(2f)
                        .setMarginBottom(0f));

        String refLabel = StringUtils.hasText(r.getMpesaReceiptNumber())
                ? "M-PESA RECEIPT NUMBER"
                : "TRANSACTION REFERENCE";
        String refValue = StringUtils.hasText(r.getMpesaReceiptNumber())
                ? r.getMpesaReceiptNumber().trim()
                : safeOrNA(r.getDirectReference());

        Cell refCell = new Cell()
                .setBorder(Border.NO_BORDER)
                .setPadding(10f)
                .setVerticalAlignment(VerticalAlignment.MIDDLE)
                .setTextAlignment(TextAlignment.RIGHT)
                .add(new Paragraph(refLabel)
                        .setFont(bold)
                        .setFontSize(8.5f)
                        .setFontColor(GREEN_700)
                        .setMargin(0f))
                .add(new Paragraph(refValue)
                        .setFont(bold)
                        .setFontSize(13f)
                        .setFontColor(SLATE_900)
                        .setMarginTop(4f)
                        .setMarginBottom(0f));

        box.addCell(amountCell);
        box.addCell(refCell);
        return box;
    }

    private Table buildPayerAndPropertyTable(Receipt r, PdfFont bold, PdfFont regular) {
        Table table = newSectionTable("PAYER & PROPERTY DETAILS", bold);
        addRow(table, "Full Name", safeOrNA(r.getFullName()), bold, regular, false);
        addRow(table, "Email Address", safeOrNA(r.getEmail()), bold, regular, true);
        addRow(table, "Phone Number", safeOrNA(r.getPhoneMsisdn()), bold, regular, false);
        addRow(table, "Property", buildPropertyDisplay(r), bold, regular, true);
        addRow(table, "Property Location", safeOrNA(r.getPropertyLocation()), bold, regular, false);
        addRow(table, "Unit Number", safeOrNA(r.getUnitNumber()), bold, regular, true);
        return table;
    }

    private Table buildTransactionTable(Receipt r, PdfFont bold, PdfFont regular) {
        Table table = newSectionTable("TRANSACTION IDENTIFICATION", bold);
        boolean shaded = false;
        addRow(table, "Receipt Number", safeOrNA(r.getReceiptNumber()), bold, regular, shaded);
        shaded = !shaded;
        if (StringUtils.hasText(r.getMpesaReceiptNumber())) {
            addRow(table, "M-Pesa Receipt No.", r.getMpesaReceiptNumber().trim(), bold, regular, shaded);
            shaded = !shaded;
        }
        if (StringUtils.hasText(r.getDirectReference())) {
            addRow(table, "Direct Reference", r.getDirectReference().trim(), bold, regular, shaded);
            shaded = !shaded;
        }
        addRow(table, "Payment Method", formatEnum(r.getPaymentMethod()), bold, regular, shaded);
        shaded = !shaded;
        addRow(table, "Payment Purpose", formatEnum(r.getPurpose()), bold, regular, shaded);
        shaded = !shaded;
        addRow(table, "Transaction Time (EAT)", formatTimestampEat(r.getTransactionTime()), bold, regular, shaded);
        shaded = !shaded;
        addRow(table, "Transaction Time (UTC)", formatTimestampUtc(r.getTransactionTime()), bold, regular, shaded);
        shaded = !shaded;
        addRow(table, "Receipt Issued At", formatTimestampUtc(r.getIssuedAt()), bold, regular, shaded);
        shaded = !shaded;
        if (StringUtils.hasText(r.getCheckoutRequestId())) {
            addRow(table, "Checkout Request ID", r.getCheckoutRequestId().trim(), bold, regular, shaded);
            shaded = !shaded;
        }
        addRow(table, "Payment Attempt ID", safeUuid(r.getPaymentAttemptId()), bold, regular, shaded);
        shaded = !shaded;
        addRow(table, "Invoice ID", safeUuid(r.getInvoiceId()), bold, regular, shaded);
        shaded = !shaded;
        addRow(table, "Idempotency Key", safeOrNA(r.getIdempotencyKey()), bold, regular, shaded);
        shaded = !shaded;
        if (StringUtils.hasText(r.getProviderDescription())) {
            addRow(table, "Status Description", r.getProviderDescription().trim(), bold, regular, shaded);
        }
        return table;
    }

    private Table newSectionTable(String title, PdfFont bold) {
        Table table = new Table(UnitValue.createPercentArray(new float[]{34f, 66f}))
                .useAllAvailableWidth()
                .setMarginBottom(11f);

        Cell sectionHeader = new Cell(1, 2)
                .setBackgroundColor(SLATE_900)
                .setBorder(Border.NO_BORDER)
                .setPaddingTop(4.5f)
                .setPaddingBottom(4.5f)
                .setPaddingLeft(10f)
                .setPaddingRight(10f)
                .add(new Paragraph(title)
                        .setFont(bold)
                        .setFontSize(8.5f)
                        .setFontColor(WHITE)
                        .setCharacterSpacing(0.5f)
                        .setMargin(0f));

        table.addHeaderCell(sectionHeader);
        return table;
    }

    private void addRow(Table table, String label, String value, PdfFont bold, PdfFont regular, boolean shaded) {
        Color bg = shaded ? SLATE_50 : WHITE;
        Border border = new SolidBorder(SLATE_200, 0.5f);

        Cell labelCell = new Cell()
                .setBackgroundColor(bg)
                .setBorder(border)
                .setPaddingTop(3.5f)
                .setPaddingBottom(3.5f)
                .setPaddingLeft(10f)
                .setPaddingRight(8f)
                .add(new Paragraph(label)
                        .setFont(bold)
                        .setFontSize(8.5f)
                        .setFontColor(SLATE_600)
                        .setMargin(0f));

        Cell valueCell = new Cell()
                .setBackgroundColor(bg)
                .setBorder(border)
                .setPaddingTop(3.5f)
                .setPaddingBottom(3.5f)
                .setPaddingLeft(8f)
                .setPaddingRight(10f)
                .add(new Paragraph(value)
                        .setFont(regular)
                        .setFontSize(8.5f)
                        .setFontColor(SLATE_900)
                        .setMargin(0f));

        table.addCell(labelCell);
        table.addCell(valueCell);
    }

    private Table buildVerificationNotice(Receipt r, PdfFont bold, PdfFont regular) {
        Table notice = new Table(UnitValue.createPercentArray(new float[]{100f}))
                .useAllAvailableWidth()
                .setBackgroundColor(SLATE_50)
                .setBorder(new SolidBorder(SLATE_200, 0.75f))
                .setMarginTop(2f)
                .setMarginBottom(10f);

        notice.addCell(new Cell()
                .setBorder(Border.NO_BORDER)
                .setPadding(8f)
                .add(new Paragraph("VERIFICATION NOTICE")
                        .setFont(bold)
                        .setFontSize(8.5f)
                        .setFontColor(SLATE_900)
                        .setMargin(0f))
                .add(new Paragraph("Keep this receipt for your records. Quote Receipt No. "
                        + safeOrNA(r.getReceiptNumber())
                        + " and Payment Attempt ID "
                        + safeUuid(r.getPaymentAttemptId())
                        + " when contacting support.")
                        .setFont(regular)
                        .setFontSize(8.2f)
                        .setFontColor(SLATE_600)
                        .setMarginTop(3f)
                        .setMarginBottom(0f)));
        return notice;
    }

    private Table buildFooter(PdfFont regular) {
        Table footer = new Table(UnitValue.createPercentArray(new float[]{100f}))
                .useAllAvailableWidth()
                .setBackgroundColor(SLATE_900);

        footer.addCell(new Cell()
                .setBorder(Border.NO_BORDER)
                .setPadding(9f)
                .add(new Paragraph("This is an electronically generated receipt issued upon verified payment. No signature is required.")
                        .setFont(regular)
                        .setFontSize(8f)
                        .setFontColor(SLATE_300)
                        .setTextAlignment(TextAlignment.CENTER)
                        .setMargin(0f))
                .add(new Paragraph("\u00A9 " + Year.now().getValue() + " Project X. All rights reserved.")
                        .setFont(regular)
                        .setFontSize(7.8f)
                        .setFontColor(SLATE_100)
                        .setTextAlignment(TextAlignment.CENTER)
                        .setMarginTop(3f)
                        .setMarginBottom(0f)));
        return footer;
    }

    private String buildPropertyDisplay(Receipt r) {
        String name = safeOrNA(r.getPropertyName());
        if (StringUtils.hasText(r.getPropertyCode())) {
            return name + " (" + r.getPropertyCode().trim() + ")";
        }
        return name;
    }

    private String formatEnum(String raw) {
        return StringUtils.hasText(raw) ? raw.trim().replace('_', ' ') : "N/A";
    }

    private String safeOrNA(String value) {
        return StringUtils.hasText(value) ? value.trim() : "N/A";
    }

    private String safeUuid(Object id) {
        return id == null ? "N/A" : id.toString();
    }
}
