import PDFDocument from 'pdfkit';
import QRCode from 'qrcode';

/**
 * Generates an A4 electronic ticket PDF with booking summary and verification QR code.
 */
export async function generateTicketPdfBuffer({
  ticketNumber,
  bookingReference,
  movieTitle,
  theatreName,
  auditoriumName,
  showDate,
  showStartTime,
  seatNumbers,
  totalAmount,
  currency = 'INR',
  verificationData
}) {
  const qrPngBuffer = await QRCode.toBuffer(verificationData, {
    width: 150,
    margin: 1
  });

  return new Promise((resolve, reject) => {
    try {
      const doc = new PDFDocument({ size: 'A4', margin: 50 });
      const chunks = [];
      doc.on('data', (chunk) => chunks.push(chunk));
      doc.on('end', () => resolve(Buffer.concat(chunks)));
      doc.on('error', reject);

      doc.font('Helvetica-Bold').fontSize(22).text('CINESWIFT ELECTRONIC TICKET', 50, 50);
      doc.lineWidth(1.5).moveTo(50, 82).lineTo(545, 82).stroke();

      let y = 105;
      doc.font('Helvetica-Bold').fontSize(16).text(`Movie: ${movieTitle || 'N/A'}`, 50, y);

      y += 30;
      doc.font('Helvetica').fontSize(12).text(`Theatre: ${theatreName || 'N/A'}`, 50, y);

      y += 20;
      doc.text(`Auditorium: ${auditoriumName || 'N/A'}`, 50, y);

      y += 20;
      doc.text(`Show Date & Time: ${showDate || ''} at ${showStartTime || ''}`, 50, y);

      y += 20;
      const seatsText =
        Array.isArray(seatNumbers) && seatNumbers.length > 0 ? seatNumbers.join(', ') : 'N/A';
      doc.font('Helvetica-Bold').text(`Seats: ${seatsText}`, 50, y);

      y += 30;
      doc.font('Helvetica').text(`Booking Reference: ${bookingReference}`, 50, y);

      y += 20;
      doc.text(`Ticket Number: ${ticketNumber}`, 50, y);

      y += 20;
      doc.font('Helvetica-Bold').text(`Total Paid: ${currency || 'INR'} ${totalAmount}`, 50, y);

      y += 30;
      doc.lineWidth(1.0).moveTo(50, y).lineTo(545, y).stroke();

      doc.image(qrPngBuffer, 50, y + 20, { width: 150, height: 150 });
      doc
        .font('Helvetica')
        .fontSize(11)
        .text('Scan this QR code at cinema turnstiles or gate entrance.', 220, y + 40)
        .text(`Verify online: /api/tickets/${ticketNumber}/verify`, 220, y + 60)
        .text('Please arrive at least 15 minutes prior to showtime.', 220, y + 80);

      doc.end();
    } catch (err) {
      reject(err);
    }
  });
}
