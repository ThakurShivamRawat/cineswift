import {
  generateTicketPdf,
  getTicketByBookingId,
  verifyTicket
} from './ticket.service.js';

export function createTicketController() {
  async function getByBooking(req, res, next) {
    try {
      const response = await getTicketByBookingId(req.params.bookingId, req.user.userId, {
        isAdmin: req.user.role === 'ADMIN'
      });
      return res.status(200).json(response);
    } catch (err) {
      return next(err);
    }
  }

  async function downloadPdf(req, res, next) {
    try {
      const pdfBuffer = await generateTicketPdf(req.params.bookingId, req.user.userId, {
        isAdmin: req.user.role === 'ADMIN'
      });
      res.setHeader(
        'Content-Disposition',
        `attachment; filename="ticket-${req.params.bookingId}.pdf"`
      );
      res.setHeader('Content-Type', 'application/pdf');
      res.setHeader('Content-Length', String(pdfBuffer.length));
      return res.status(200).send(pdfBuffer);
    } catch (err) {
      return next(err);
    }
  }

  async function verify(req, res, next) {
    try {
      const response = await verifyTicket(req.params.ticketNumber);
      return res.status(200).json(response);
    } catch (err) {
      return next(err);
    }
  }

  return {
    getByBooking,
    downloadPdf,
    verify
  };
}
