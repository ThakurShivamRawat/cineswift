package com.cineswift.ticket.internal.pdf;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.springframework.stereotype.Component;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

@Component
public class TicketPdfGenerator {

    private final QrCodeGenerator qrCodeGenerator;

    public TicketPdfGenerator(QrCodeGenerator qrCodeGenerator) {
        this.qrCodeGenerator = qrCodeGenerator;
    }

    public byte[] generateTicketPdf(
            String ticketNumber,
            String bookingReference,
            String movieTitle,
            String theatreName,
            String auditoriumName,
            LocalDate showDate,
            LocalTime showStartTime,
            List<String> seatNumbers,
            BigDecimal totalAmount,
            String currency,
            String verificationData) {

        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            document.addPage(page);

            PDType1Font fontBold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            PDType1Font fontRegular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);

            try (PDPageContentStream contentStream = new PDPageContentStream(document, page)) {
                // Header Banner
                contentStream.beginText();
                contentStream.setFont(fontBold, 22);
                contentStream.newLineAtOffset(50, 780);
                contentStream.showText("CINESWIFT ELECTRONIC TICKET");
                contentStream.endText();

                contentStream.setLineWidth(1.5f);
                contentStream.moveTo(50, 765);
                contentStream.lineTo(550, 765);
                contentStream.stroke();

                // Movie Details
                float y = 730;
                contentStream.beginText();
                contentStream.setFont(fontBold, 16);
                contentStream.newLineAtOffset(50, y);
                contentStream.showText("Movie: " + (movieTitle != null ? movieTitle : "N/A"));
                contentStream.endText();

                y -= 30;
                contentStream.beginText();
                contentStream.setFont(fontRegular, 12);
                contentStream.newLineAtOffset(50, y);
                contentStream.showText("Theatre: " + (theatreName != null ? theatreName : "N/A"));
                contentStream.endText();

                y -= 20;
                contentStream.beginText();
                contentStream.setFont(fontRegular, 12);
                contentStream.newLineAtOffset(50, y);
                contentStream.showText("Auditorium: " + (auditoriumName != null ? auditoriumName : "N/A"));
                contentStream.endText();

                y -= 20;
                contentStream.beginText();
                contentStream.setFont(fontRegular, 12);
                contentStream.newLineAtOffset(50, y);
                contentStream.showText("Show Date & Time: " + (showDate != null ? showDate.toString() : "")
                        + " at " + (showStartTime != null ? showStartTime.toString() : ""));
                contentStream.endText();

                y -= 20;
                contentStream.beginText();
                contentStream.setFont(fontBold, 12);
                contentStream.newLineAtOffset(50, y);
                String seatsText = (seatNumbers != null && !seatNumbers.isEmpty())
                        ? String.join(", ", seatNumbers)
                        : "N/A";
                contentStream.showText("Seats: " + seatsText);
                contentStream.endText();

                y -= 30;
                contentStream.beginText();
                contentStream.setFont(fontRegular, 12);
                contentStream.newLineAtOffset(50, y);
                contentStream.showText("Booking Reference: " + bookingReference);
                contentStream.endText();

                y -= 20;
                contentStream.beginText();
                contentStream.setFont(fontRegular, 12);
                contentStream.newLineAtOffset(50, y);
                contentStream.showText("Ticket Number: " + ticketNumber);
                contentStream.endText();

                y -= 20;
                contentStream.beginText();
                contentStream.setFont(fontBold, 12);
                contentStream.newLineAtOffset(50, y);
                contentStream.showText("Total Paid: " + (currency != null ? currency : "INR") + " " + totalAmount);
                contentStream.endText();

                // Draw Separator
                y -= 25;
                contentStream.setLineWidth(1.0f);
                contentStream.moveTo(50, y);
                contentStream.lineTo(550, y);
                contentStream.stroke();

                // QR Code
                BufferedImage qrImage = qrCodeGenerator.generateQrCodeImage(verificationData, 150, 150);
                PDImageXObject qrImageXObject = LosslessFactory.createFromImage(document, qrImage);
                contentStream.drawImage(qrImageXObject, 50, y - 170, 150, 150);

                // Instructions next to QR Code
                contentStream.beginText();
                contentStream.setFont(fontRegular, 11);
                contentStream.newLineAtOffset(220, y - 50);
                contentStream.showText("Scan this QR code at cinema turnstiles or gate entrance.");
                contentStream.newLineAtOffset(0, -20);
                contentStream.showText("Verify online: /api/tickets/" + ticketNumber + "/verify");
                contentStream.newLineAtOffset(0, -20);
                contentStream.showText("Please arrive at least 15 minutes prior to showtime.");
                contentStream.endText();
            }

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            document.save(baos);
            return baos.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to generate PDF ticket", e);
        }
    }
}

