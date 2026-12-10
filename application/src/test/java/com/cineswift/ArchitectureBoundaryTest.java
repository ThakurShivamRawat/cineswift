package com.cineswift;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class ArchitectureBoundaryTest {

    private void assertNoForbiddenImports(String moduleFolder, String forbiddenImportPrefix) throws IOException {
        Path modulePath = Paths.get("src", "main", "java", "com", "cineswift", moduleFolder);
        assertThat(Files.exists(modulePath))
                .withFailMessage("Module directory does not exist: %s", modulePath)
                .isTrue();

        try (Stream<Path> paths = Files.walk(modulePath)) {
            List<Path> javaFiles = paths
                    .filter(Files::isRegularFile)
                    .filter(path -> path.toString().endsWith(".java"))
                    .toList();

            assertThat(javaFiles).isNotEmpty();

            for (Path javaFile : javaFiles) {
                List<String> lines = Files.readAllLines(javaFile);
                for (int i = 0; i < lines.size(); i++) {
                    String line = lines.get(i).trim();
                    if (line.startsWith("import " + forbiddenImportPrefix)) {
                        throw new AssertionError(String.format(
                                "Architecture boundary violation in %s at line %d: '%s' (Forbidden import: %s)",
                                javaFile.getFileName(), i + 1, line, forbiddenImportPrefix));
                    }
                }
            }
        }
    }

    @Test
    @DisplayName("Boundary Rule 1: auth must never import user.internal.*")
    void authMustNotImportUserInternal() throws IOException {
        assertNoForbiddenImports("auth", "com.cineswift.user.internal");
    }

    @Test
    @DisplayName("Boundary Rule 2: theatre must never import user.internal.*")
    void theatreMustNotImportUserInternal() throws IOException {
        assertNoForbiddenImports("theatre", "com.cineswift.user.internal");
    }

    @Test
    @DisplayName("Boundary Rule 3: movie must never import show.*")
    void movieMustNotImportShow() throws IOException {
        assertNoForbiddenImports("movie", "com.cineswift.show");
    }

    @Test
    @DisplayName("Boundary Rule 4: show must never import movie.internal.*")
    void showMustNotImportMovieInternal() throws IOException {
        assertNoForbiddenImports("show", "com.cineswift.movie.internal");
    }

    @Test
    @DisplayName("Boundary Rule 5: show must never import schedule.internal.*")
    void showMustNotImportScheduleInternal() throws IOException {
        assertNoForbiddenImports("show", "com.cineswift.schedule.internal");
    }

    @Test
    @DisplayName("Boundary Rule 6: show must never import theatre.internal.*")
    void showMustNotImportTheatreInternal() throws IOException {
        assertNoForbiddenImports("show", "com.cineswift.theatre.internal");
    }

    @Test
    @DisplayName("Boundary Rule 7: schedule must never import movie.internal.*")
    void scheduleMustNotImportMovieInternal() throws IOException {
        assertNoForbiddenImports("schedule", "com.cineswift.movie.internal");
    }

    @Test
    @DisplayName("Boundary Rule 8: show must never import user.internal.*")
    void showMustNotImportUserInternal() throws IOException {
        assertNoForbiddenImports("show", "com.cineswift.user.internal");
    }

    @Test
    @DisplayName("Boundary Rule 9: booking must never import theatre.internal.*")
    void bookingMustNotImportTheatreInternal() throws IOException {
        assertNoForbiddenImports("booking", "com.cineswift.theatre.internal");
    }

    @Test
    @DisplayName("Boundary Rule 10: booking must never import show.internal.*")
    void bookingMustNotImportShowInternal() throws IOException {
        assertNoForbiddenImports("booking", "com.cineswift.show.internal");
    }

    @Test
    @DisplayName("Boundary Rule 11: booking must never import movie.internal.*")
    void bookingMustNotImportMovieInternal() throws IOException {
        assertNoForbiddenImports("booking", "com.cineswift.movie.internal");
    }

    @Test
    @DisplayName("Boundary Rule 12: booking must never import schedule.internal.*")
    void bookingMustNotImportScheduleInternal() throws IOException {
        assertNoForbiddenImports("booking", "com.cineswift.schedule.internal");
    }

    @Test
    @DisplayName("Boundary Rule 13: booking must never import user.internal.*")
    void bookingMustNotImportUserInternal() throws IOException {
        assertNoForbiddenImports("booking", "com.cineswift.user.internal");
    }

    @Test
    @DisplayName("Boundary Rule 14: show must never import booking.internal.*")
    void showMustNotImportBookingInternal() throws IOException {
        assertNoForbiddenImports("show", "com.cineswift.booking.internal");
    }

    @Test
    @DisplayName("Boundary Rule 15: theatre must never import booking.internal.*")
    void theatreMustNotImportBookingInternal() throws IOException {
        assertNoForbiddenImports("theatre", "com.cineswift.booking.internal");
    }

    @Test
    @DisplayName("Boundary Rule 16: movie must never import booking.*")
    void movieMustNotImportBooking() throws IOException {
        assertNoForbiddenImports("movie", "com.cineswift.booking");
    }

    @Test
    @DisplayName("Boundary Rule 17: payment must never import booking.internal.*")
    void paymentMustNotImportBookingInternal() throws IOException {
        assertNoForbiddenImports("payment", "com.cineswift.booking.internal");
    }

    @Test
    @DisplayName("Boundary Rule 18: payment must never import ticket.internal.*")
    void paymentMustNotImportTicketInternal() throws IOException {
        assertNoForbiddenImports("payment", "com.cineswift.ticket.internal");
    }

    @Test
    @DisplayName("Boundary Rule 19: payment must never import notification.internal.*")
    void paymentMustNotImportNotificationInternal() throws IOException {
        assertNoForbiddenImports("payment", "com.cineswift.notification.internal");
    }

    @Test
    @DisplayName("Boundary Rule 20: ticket must never import booking.internal.*")
    void ticketMustNotImportBookingInternal() throws IOException {
        assertNoForbiddenImports("ticket", "com.cineswift.booking.internal");
    }

    @Test
    @DisplayName("Boundary Rule 21: ticket must never import show.internal.*")
    void ticketMustNotImportShowInternal() throws IOException {
        assertNoForbiddenImports("ticket", "com.cineswift.show.internal");
    }

    @Test
    @DisplayName("Boundary Rule 22: ticket must never import theatre.internal.*")
    void ticketMustNotImportTheatreInternal() throws IOException {
        assertNoForbiddenImports("ticket", "com.cineswift.theatre.internal");
    }

    @Test
    @DisplayName("Boundary Rule 23: ticket must never import movie.internal.*")
    void ticketMustNotImportMovieInternal() throws IOException {
        assertNoForbiddenImports("ticket", "com.cineswift.movie.internal");
    }

    @Test
    @DisplayName("Boundary Rule 24: ticket must never import payment.internal.*")
    void ticketMustNotImportPaymentInternal() throws IOException {
        assertNoForbiddenImports("ticket", "com.cineswift.payment.internal");
    }

    @Test
    @DisplayName("Boundary Rule 25: booking must never import payment.internal.*")
    void bookingMustNotImportPaymentInternal() throws IOException {
        assertNoForbiddenImports("booking", "com.cineswift.payment.internal");
    }

    @Test
    @DisplayName("Boundary Rule 26: booking must never import ticket.internal.*")
    void bookingMustNotImportTicketInternal() throws IOException {
        assertNoForbiddenImports("booking", "com.cineswift.ticket.internal");
    }

    @Test
    @DisplayName("Boundary Rule 27: notification must never import payment.internal.*")
    void notificationMustNotImportPaymentInternal() throws IOException {
        assertNoForbiddenImports("notification", "com.cineswift.payment.internal");
    }

    @Test
    @DisplayName("Boundary Rule 28: notification must never import ticket.internal.*")
    void notificationMustNotImportTicketInternal() throws IOException {
        assertNoForbiddenImports("notification", "com.cineswift.ticket.internal");
    }

    @Test
    @DisplayName("Boundary Rule 29: notification must never import booking.internal.*")
    void notificationMustNotImportBookingInternal() throws IOException {
        assertNoForbiddenImports("notification", "com.cineswift.booking.internal");
    }
}

