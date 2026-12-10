# CineSwift — Schedule, Show, Inventory, Hold, Booking & Reservation Workflow Walkthrough

This document describes the implemented workflow, lifecycle state machines, transactional locking order, cross-module guards, PostgreSQL constraints, Redis cache consistency, and testing safeguards for **Resources 14–21**:

- **Resource 14**: Schedule (`com.cineswift.schedule`)
- **Resource 15**: Schedule–Movie Release Association (`schedule_movie_release`)
- **Resource 16**: Show (`com.cineswift.show`)
- **Resource 17**: Show Section Price (`com.cineswift.booking`)
- **Resource 18**: Show Inventory (`com.cineswift.booking`)
- **Resource 19**: Hold (`com.cineswift.booking`)
- **Resource 20**: Booking (`com.cineswift.booking`)
- **Resource 21**: Booking Seat (`com.cineswift.booking`)
- **Admin Reservation Settings**: (`com.cineswift.booking`)

---

## 1. Overview & Modular Monolith Architecture

CineSwift follows a strict Spring Boot modular monolith layout where cross-module collaboration happens only through published `api` services, SPI interfaces, and domain events:

- **`schedule` module**: Manages weekly theatre programming windows, `DRAFT -> ACTIVE -> INACTIVE / EXPIRED` transitions, and schedule–release associations (`ScheduleController`, `ScheduleServiceImpl`, `ScheduleExpirationWorker`).
- **`show` module**: Manages auditorium show slots, time conflict validation, customer vs management visibility, single-show and schedule-wide cancellation, and completion (`ShowController`, `ShowServiceImpl`, `ShowCompletionWorker`).
- **`booking` module**: Owns `show_section_prices`, `show_inventory` provisioning and cache-aside reads, seat holds (`HoldServiceImpl`, `HoldExpirationScheduler`, `HoldExpirationWorker`), bookings and booking seats (`BookingServiceImpl`), admin reservation settings (`ReservationSettingsServiceImpl`), and deactivation/modification guards (`BookingShowModificationGuard`, `BookingTheatreDeactivationGuard`).
- **`theatre` / `movie` / `payment` / `ticket` / `notification` modules**: Provide upstream hierarchy locks and downstream cascading/historical operations.

---

## 2. Resource 14: Schedule & Friday–Thursday Week Model

Schedules organize shows at a theatre into standard Friday-to-Thursday operating weeks:

1. **Date & Booking Window Rules (`ScheduleServiceImpl.validateScheduleDates`)**:
   - `fromDate` must be a `DayOfWeek.FRIDAY`.
   - `toDate` must equal `fromDate.plusDays(6)` (`DayOfWeek.THURSDAY`).
   - `bookingStartDate` must satisfy `fromDate - 7 days <= bookingStartDate <= fromDate`.
   - **Ongoing-Week Creation**: `createSchedule` requires `!toDate.isBefore(today)` (measured using the injected `Clock` in `Asia/Kolkata`), so a Theatre Host can create a schedule for an active Friday–Thursday week whose `fromDate` has already started as long as `toDate >= today`. Entirely past windows (`toDate < today`) are rejected.
2. **Overlap & Uniqueness Enforcement**:
   - Application layer: `ScheduleServiceImpl` locks the parent `Theatre` (`lockTheatreForUpdate`) and checks `ScheduleRepository.existsOverlappingSchedule(...)`, throwing `DuplicateScheduleException` (`409 Conflict`).
   - Database layer: PostgreSQL enforces `uk_schedules_theatre_dates` and the GiST exclusion constraint `excl_schedules_theatre_daterange` (`EXCLUDE USING gist (theatre_id WITH =, daterange(from_date, to_date, '[]') WITH &&)`). `ScheduleServiceImpl` catches `DataIntegrityViolationException` referencing either constraint and translates it into `DuplicateScheduleException`.
3. **Update Freeze Guards (`updateSchedule`)**:
   - `EXPIRED` schedules cannot be modified (`409 Conflict`).
   - Changing `scheduleStatus` via `PUT /api/schedules/{scheduleId}` is rejected (`409 Conflict`); callers must use the explicit lifecycle endpoints.
   - `fromDate` and `toDate` cannot be modified once customer holds or bookings exist for any show in the schedule.
   - `bookingStartDate` cannot be modified once `!today.isBefore(schedule.getBookingStartDate())` (booking window has opened) or customer holds/bookings exist.
   - Shrinking the window is blocked if any show in the schedule falls outside `[effectiveFromDate, effectiveToDate]` (`ScheduleDependencyConflictException`).
4. **Caller-Specific Schedule Read Visibility (`ScheduleController` & `ScheduleServiceImpl`)**:
   - **Owning `HOST` and `ADMIN`**: Can read all Schedule statuses (`DRAFT`, `ACTIVE`, `INACTIVE`, `EXPIRED`) and schedule–movie release associations on both `ACTIVE` and `INACTIVE` Theatres (`findByTheatreId`, `getVisibleScheduleById`, `getVisibleMovieReleasesForSchedule`).
   - **`CUSTOMER` and non-owning `HOST`**: See only `ACTIVE` Schedules on `ACTIVE` Theatres (`findByTheatreIdAndScheduleStatus(theatreId, ScheduleStatus.ACTIVE)`); accessing a non-`ACTIVE` Theatre or non-`ACTIVE` Schedule (or its movie-releases) returns `404 NotFound` without leaking private records. Internal `ScheduleService.getScheduleById` remains unfiltered for cross-module workflows.

---

## 3. Schedule Lifecycle Transitions (`DRAFT`, `ACTIVE`, `INACTIVE`, `EXPIRED`)

| Transition | Trigger / Endpoint | Rules & Side Effects |
| --- | --- | --- |
| `DRAFT -> ACTIVE` | `POST /api/schedules/{scheduleId}/publish` | Requires active Theatre and active Host owner, and at least one associated `Movie` + `MovieRelease` that are both `ACTIVE`. |
| `ACTIVE -> INACTIVE` (`MAINTENANCE`) | `POST /api/schedules/{scheduleId}/deactivate` (`mode=MAINTENANCE`) | Preserves existing `SCHEDULED` shows, holds, and `PENDING_PAYMENT`/`CONFIRMED` bookings. Blocks new shows, holds, and bookings. Records post-commit `[NOTIFICATION]` events once per `CONFIRMED` booking (`sendScheduleMaintenanceNotification`). Repeated `MAINTENANCE` calls on an already-`INACTIVE` schedule are idempotent with no duplicate notifications. |
| `ACTIVE` / `INACTIVE` -> `INACTIVE` (`CANCEL_ALL_SHOWS`) | `POST /api/schedules/{scheduleId}/deactivate` (`mode=CANCEL_ALL_SHOWS`, nonblank `cancellationReason <= 500` chars) | Cancels all `SCHEDULED` shows in the schedule in `showId ASC` order via `ShowService.cancelScheduledShowsForScheduleInTx`, cascades booking cancellation, payment refund coordination, ticket cancellation, and post-commit `[NOTIFICATION]` recording. Skips already-`CANCELLED` and `COMPLETED` shows. Allowed on both `ACTIVE` and already-`INACTIVE` (post-`MAINTENANCE`) schedules. |
| `INACTIVE -> ACTIVE` | `POST /api/schedules/{scheduleId}/reactivate` | Validates active Host, active Theatre, and `toDate >= today`. Idempotent no-op if already `ACTIVE`. Returns `409 Conflict` for `DRAFT` or `EXPIRED`. |
| `DRAFT -> INACTIVE` | Disallowed manually (`409 Conflict`); automatic Theatre deactivation (`deactivateAllSchedulesForTheatres`) transitions non-expired `DRAFT`/`ACTIVE` schedules to `INACTIVE`. |
| `* -> EXPIRED` | Automated `ScheduleExpirationWorker` | Transitions past-end schedules to terminal `EXPIRED` status. `EXPIRED` cannot be updated or reactivated. |

---

## 4. Resource 15: Schedule–Movie Release Association

- `POST /api/schedules/{scheduleId}/movie-releases` (`addMovieReleaseToSchedule`):
  - Locks `Theatre` (`FOR UPDATE`) and `Schedule` (`FOR UPDATE`), verifies ownership/admin authority and `ScheduleStatus != EXPIRED`.
  - Verifies both the `Movie` and `MovieRelease` are `ACTIVE` (`getMovieRelease(movieId, movieReleaseId, true)`), rejecting inactive entities with `409 Conflict`.
  - Rejects duplicate links with `DuplicateScheduleMovieReleaseException`.
- `DELETE /api/schedules/{scheduleId}/movie-releases/{movieId}/{movieReleaseId}` (`removeMovieReleaseFromSchedule`):
  - Checks `ShowService.existsShowForScheduleAndMovieRelease(...)` and PostgreSQL FK `fk_shows_schedule_movie_release`; blocks removal with `ScheduleDependencyConflictException` (`409 Conflict`) if any show references that release in the schedule.

---

## 5. Resource 16: Show Scheduling, Time Conflict & Visibility

1. **Creation (`createShow`)**:
   - Locks parent `Theatre` (`FOR SHARE`), `Auditorium` (`FOR SHARE` for scheduling), `Schedule` (`FOR SHARE`), `Movie` (`FOR SHARE`), `MovieRelease` (`FOR SHARE`), and `Projection` (`FOR SHARE`).
   - Validates `TheatreStatus.ACTIVE`, `AuditoriumStatus.ACTIVE`, active Host owner, active Movie/MovieRelease/Projection, Movie–Projection pairing, and Schedule–MovieRelease association (`ScheduleService.isMovieReleaseScheduled`).
   - Enforces `showDate` within `[schedule.fromDate, schedule.toDate]` and show start datetime in the future (`LocalDateTime.of(showDate, showStartTime).isAfter(now)`).
   - Checks overlapping shows in the same auditorium (`duration + buffer`, ignoring `CANCELLED` shows; completed/scheduled overlap rules respected).
   - Provisions `show_inventory` rows via `ShowInventoryProvisioner.provisionInventoryForShow`.
2. **Modification (`updateShow`)**:
   - Only `SCHEDULED` shows can be modified (`ShowTerminalStateIntegrationTest`, `409 Conflict` for `CANCELLED` / `COMPLETED`).
   - Status transitions (`showStatus`) via `PUT /api/shows/{showId}` are rejected (`409 Conflict`).
   - Structural fields (`showDate`, `showStartTime`, `auditoriumId`, `movieId`, `movieReleaseId`, `projectionId`) cannot change once customer holds or bookings exist (`BookingShowModificationGuard`), and updated start datetime must remain in the future.
   - Changing `auditoriumId` rebuilds unbooked inventory cleanly for the new auditorium.
3. **Browsing & Privilege Visibility**:
   - **Customers / non-owning Users**: `GET /api/schedules/{scheduleId}/shows` returns `[]` (`200 OK`) when the schedule is non-`ACTIVE`, theatre is non-`ACTIVE`, or auditorium is non-`ACTIVE`, filtering hidden shows. `GET /api/shows/{showId}` and `GET /api/shows/{showId}/inventory` return `404 NotFound` (`ShowNotFoundException`) unless the schedule and full parent hierarchy (`Theatre`, `Auditorium`, `Movie`, `MovieRelease`, `Projection`) are `ACTIVE` and the show is `SCHEDULED`.
   - **Owning `HOST` and `ADMIN`**: Retain full `200 OK` management visibility across `/api/schedules/{scheduleId}/shows`, `/api/shows/{showId}`, and `/api/shows/{showId}/inventory` even when a parent hierarchy resource or schedule is `INACTIVE`.
4. **Completion (`ShowCompletionWorker`)**:
   - Cursor-paginated keyset worker polling past-end `SCHEDULED` shows in independent `REQUIRES_NEW` transactions so one failed row cannot stall later candidates.

---

## 6. Show Cancellation Cascade & Refunds

- `POST /api/shows/{showId}/cancel` (`ShowServiceImpl.cancelShow`) requires nonblank `cancellationReason` (`<= 500` chars).
- Inside the transaction (`cancelSingleShowEntityInTx` / `cancelScheduledShowsForScheduleInTx`):
  1. Locks the show and transitions `SCHEDULED -> CANCELLED` (rejecting already `COMPLETED` or `CANCELLED` single-show requests; skipping non-`SCHEDULED` shows during bulk schedule `CANCEL_ALL_SHOWS`).
  2. Captures affected `CONFIRMED` / `PENDING_PAYMENT` booking IDs prior to cascading cancellation.
  3. Invokes `BookingShowModificationGuard.onShowCancelled(showId)` to cancel active bookings (`PENDING_PAYMENT` / `CONFIRMED -> CANCELLED`), transition applied payments to `RefundStatus.REQUIRED` (via `PaymentBookingCancellationHandler`), cancel issued tickets (via `TicketBookingCancellationHandler`), release Redis/DB holds, and evict show inventory cache post-commit.
  4. Reloads post-cascade payment and refund statuses for each captured booking and registers `TransactionSynchronization.afterCommit()` callbacks invoking `NotificationService.sendShowCancellationNotification(...)`.

---

## 7. Resource 17: Show Section Price & Snapshot Pricing

- Endpoints in `ShowPricingController`: `GET`, `PUT`, and `PATCH` on `/api/shows/{showId}/pricing`.
- `ShowPricingServiceImpl.replaceShowPricing` supports partial section lists on both `PUT` and `PATCH`:
  - Locks `Show`, validates owner/admin permissions, rejects `CANCELLED`/`COMPLETED` shows (`409 Conflict`).
  - Validates positive prices (`chk_ssp_price_positive`), rejects duplicate `sectionId` entries in the same request, and verifies every requested `sectionId` belongs to `show.getAuditoriumId()` and is non-`DELETED`.
  - Updates/inserts prices only for the supplied sections while leaving unmentioned sections in `show_section_prices` untouched.
- **Snapshot Immutability**: `BookingServiceImpl` persists each seat's `ShowSectionPrice.price` into `BookingSeat.price` at booking creation time. Subsequent updates to `show_section_prices` never alter historical `BookingSeat.price` or `Booking.totalAmount`.

---

## 8. Resource 18: Show Inventory Provisioning, Cache-Aside & State Transitions

1. **Inventory States & PostgreSQL Constraints**:
   - `ShowInventoryStatus`: `AVAILABLE`, `HELD`, `BOOKED`, `INACTIVE`.
   - Enforced by PostgreSQL constraint `chk_show_inventory_status`.
   - Hold metadata constraint `chk_show_inventory_hold_metadata`: Ensures `hold_id`, `held_by_user_id`, and `hold_expires_at` are non-null when `status = 'HELD'`, and strictly null when `status = 'BOOKED'`.
2. **Provisioning (`ShowInventoryProvisionerImpl`)**:
   - Provisions `show_inventory` rows for every non-`DELETED` seat in the show's auditorium.
   - `SeatStatus.ACTIVE` inside `SectionStatus.ACTIVE` -> `AVAILABLE`.
   - Non-`DELETED` seats where the seat or parent section is `INACTIVE` -> `INACTIVE`.
3. **Redis Cache-Aside Architecture (`ShowInventoryServiceImpl`)**:
   - Cached key: `cineswift:inventory:{showId}`.
   - Generation token: `cineswift:inventory:gen:{showId}`.
   - Distributed lock: `cineswift:lock:inventory:{showId}`.
   - Cache invalidation (`InventoryCacheEvictor`): Atomically generates a new UUID for the generation token and deletes the cached key strictly post-commit via `TransactionSynchronization.afterCommit()`.
4. **Deactivation & Reactivation Sync (`BookingTheatreInventorySyncHandler`)**:
   - **Deactivation**: Transitions `AVAILABLE -> INACTIVE`, releases any affected `HELD` seats, preserves `BOOKED` rows, and evicts cache post-commit.
   - **Reactivation**: Transitions `INACTIVE -> AVAILABLE` when both Section and Seat are `ACTIVE` and no active booking holds the seat.

---

## 9. Resource 19: Seat Holds, 10-Seat Limit & Exact Expiration Architecture

1. **Hold Creation (`HoldServiceImpl.createHold`)**:
   - **10-Seat Limit**: Enforces at most 10 seats per request (`@Size(min = 1, max = 10)` on `CreateHoldRequest` and service-level validation throwing `SeatLimitExceededException`).
   - **Priced Sections Precondition**: Verifies all active sections with active seats in the auditorium have configured prices (`ensureAllEligibleSectionsPriced`).
   - **Deterministic Locking**: Locks parent `Show` (`FOR SHARE`), then target `show_inventory` rows in `seatId ASC` order (`FOR UPDATE`) to prevent deadlocks.
   - **Active Hierarchy Check**: Verifies all target seats belong to the show's auditorium, are in `AVAILABLE` status, and have active `Section` and `Seat` parent entities.
   - **Duration**: Uses `ReservationSettingsService.getHoldDurationSeconds()` (default 600s, configurable by ADMIN).
2. **Exact Expiration Dispatch (`HoldExpirationScheduler`)**:
   - Uses Spring's `TaskScheduler` to schedule an expiration task for the exact `holdExpiresAt` instant.
   - **Post-Commit Only**: Scheduled strictly inside `TransactionSynchronization.afterCommit()`.
   - **Fault Tolerance**: If `TaskScheduler` registration throws an exception post-commit, the error is logged and the committed Hold transaction is never failed. The periodic recovery scan reclaims the hold.
3. **Multi-Tiered Expiration Recovery**:
   - **Periodic Scan**: Runs a background recovery scan every 1 second to reclaim expired unreleased holds.
   - **Startup Backlog Drain (`HoldStartupRecoveryWorker`)**: Runs at application startup with cursor pagination (`id > lastId ASC`), tracking candidates separately from successful reclamations so inconsistent groups never stall subsequent candidates.
4. **Hierarchy-Aware Hold Reclamation (`HoldExpirationWorker` & `ShowInventoryStatusHelper`)**:
   - Inspects the full parent hierarchy: `Auditorium`, `Section`, and `Seat`.
   - A seat returns to `AVAILABLE` only if `AuditoriumStatus.ACTIVE`, `SectionStatus.ACTIVE`, and `SeatStatus.ACTIVE` are all met.
   - If any parent entity is `INACTIVE`, the seat returns to `INACTIVE`.
   - **Race Protection**: Expiration worker skips inventory rows that have already transitioned to `BOOKED`.
   - **Whole-Group Integrity**: Reclaims all seats in a multi-seat hold atomically. Inconsistent groups fail safely without partial inventory corruption.

---

## 10. Resource 20: Booking Management & Lifecycle

1. **Booking Lifecycle & Statuses**:
   - `BookingStatus`: `PENDING_PAYMENT`, `CONFIRMED`, `CANCELLED`, `EXPIRED`.
   - **10-Seat Limit**: Enforced on `CreateBookingRequest` (`@Size(min = 1, max = 10)`) and service layer.
2. **Hold-to-Booking Conversion (`BookingServiceImpl.createBooking`)**:
   - Verifies the hold exists, matches the calling user, and has not expired.
   - Validates that parent `Theatre`, `Auditorium`, and `Schedule` are active.
   - Transitions `show_inventory` rows from `HELD` to `BOOKED` and clears hold metadata.
   - Calculates `totalAmount` by summing snapshot prices from `show_section_prices`.
   - Sets `paymentDeadline` using `ReservationSettingsService.getPaymentDeadlineSeconds()` (default 600s).
   - Generates initial `PENDING_PAYMENT` booking and child `BookingSeat` records with status `BOOKED`.
3. **Payment Completion & Ticket Issuance**:
   - Upon payment success (`PaymentServiceImpl.simulatePaymentOutcome`), transitions `PENDING_PAYMENT -> CONFIRMED`.
   - Issues tickets with 36-character unique numbers (`"TKT-" + 32 uppercase hex`).
   - Registers post-commit `[NOTIFICATION]` log recording.
4. **Customer Cancellation Cutoff & Admin Override (`cancelBooking`)**:
   - Requires non-blank `cancellationReason` (`<= 100` characters, independent from the separate Show cancellation reason limit of 500 characters).
   - **Customer Cutoff**: Customers can only cancel if `now < showStartTime` and the show is not in `COMPLETED` status. If `now >= showStartTime` or the show is `COMPLETED`, customer cancellation is rejected (`409 Conflict`).
   - **Admin Operational Override**: Administrators (`ROLE_ADMIN`) have override privilege to cancel bookings at any time, including after show start or for completed shows, to resolve customer disputes or operational issues (requiring non-blank reason `<= 100` characters).
   - **Cancellation Cascade**: Transitions `BookingStatus` to `CANCELLED`, updates `BookingSeat.seatStatus` to `CANCELLED`, transitions payment to `RefundStatus.REQUIRED`, cancels tickets, releases inventory rows back to `AVAILABLE` (if still owned by the booking), and evicts cache post-commit.

---

## 11. Resource 21: BookingSeat Lifecycle, Immutability & Rebooking

1. **Lifecycle & Status Transitions**:
   - Initial status: `BOOKED`.
   - On booking cancellation or payment deadline expiration: `BOOKED -> CANCELLED`.
   - Enforced by PostgreSQL constraint `chk_booking_seats_status` (`BOOKED`, `CANCELLED`).
2. **Permanent Historical Retention**:
   - `BookingSeat` records are retained permanently for financial audit and reporting.
   - **No physical deletion** (`DELETE FROM booking_seats`) is ever permitted.
3. **Snapshot Immutability**:
   - `price`, `seatId`, and `sectionId` snapshots remain frozen permanently from booking creation time.
   - Subsequent price updates on `show_section_prices` never alter historical `BookingSeat.price`.
4. **Partial Unique Index & Safe Rebooking**:
   - PostgreSQL enforces partial unique index:
     ```sql
     CREATE UNIQUE INDEX uk_booking_seats_active 
     ON booking_seats (show_id, seat_id) 
     WHERE (seat_status = 'BOOKED');
     ```
   - **Simultaneous Active Prevention**: Strictly prevents two active bookings from holding the same seat simultaneously.
   - **Rebooking Enabled**: When a booking is cancelled or expires, its `BookingSeat` status transitions to `CANCELLED`, freeing the partial index constraint and allowing the seat to be re-held and re-booked by another customer.

---

## 12. Admin Reservation Settings (Hold Duration & Payment Deadline)

1. **Endpoints & Access Control (`ReservationSettingsController`)**:
   - `GET /api/admin/reservation-settings`: Retrieves current settings.
   - `PUT /api/admin/reservation-settings`: Updates settings.
   - Access is restricted exclusively to `ROLE_ADMIN`.
2. **Singleton Configuration Entity (`reservation_settings`)**:
   - Fixed singleton record with `id = 1`.
   - Default values initialized at startup: `holdDurationSeconds = 600` (10 minutes), `paymentDeadlineSeconds = 600` (10 minutes).
3. **Validation & Database Constraints**:
   - **Positive Values Only**: Both `holdDurationSeconds` and `paymentDeadlineSeconds` must be `>= 1` second (`@Min(1)` on `UpdateReservationSettingsRequest` and service-level validation). Unapproved 60s/3600s limits are removed.
   - PostgreSQL check constraints enforced idempotently at startup:
     - `chk_reservation_settings_hold_duration_positive` (`hold_duration_seconds > 0`)
     - `chk_reservation_settings_payment_deadline_positive` (`payment_deadline_seconds > 0`)
4. **Missing Row Safety**:
   - If row `id = 1` is unexpectedly missing from the database after startup initialization, `ReservationSettingsServiceImpl` throws `IllegalStateException` immediately rather than silently returning default values.
5. **Transactional Integrity**:
   - Updates use pessimistic write locking (`findByIdForUpdate` / `PESSIMISTIC_WRITE`) to ensure safe atomic updates.

---

## 13. Theatre, Auditorium, Section & Seat Deactivation vs Permanent Soft-Deletion

Finalized separation between **Deactivation** (`validateCanDeactivate*`) and **Permanent Soft-Deletion** (`validateCanDelete*`):

- **Deactivation is Permitted Despite Active Commitments**:
  - `TheatreService.deactivateTheatre`, `AuditoriumService.deactivateAuditorium`, `SectionService.deactivateSection`, and `SeatService.deactivateSeat` succeed even when `SCHEDULED` shows, unexpired holds, or `PENDING_PAYMENT`/`CONFIRMED` bookings exist.
  - Parent Theatre/Auditorium deactivation does **not** automatically cancel existing `SCHEDULED` shows or existing bookings.
  - New show creation, new seat holds, and new bookings (`BookingServiceImpl.createBooking`) are blocked while parent resources or schedules are `INACTIVE`.
  - Unconverted active holds retain their original expiry timestamps (`hold_expires_at`) but are rejected when attempting booking conversion (`createBooking` -> `409 Conflict`).
  - Existing `PENDING_PAYMENT` bookings retain their `paymentDeadline` and can still complete eligible payments (`PaymentServiceImpl.simulatePaymentOutcome` -> `CONFIRMED` + `ACTIVE` ticket).
  - Existing `CONFIRMED` bookings and `ACTIVE` tickets remain valid, downloadable (`TicketServiceImpl.generateTicketPdf`), and verifiable (`TicketServiceImpl.verifyTicket`) using unfiltered historical lookups (`ShowService.findHistoricalShowById`).
- **Permanent Soft-Deletion Remains Strictly Guarded (`validateCanDelete*`)**:
  - `TheatreDeactivationGuard` implementations (`ShowTheatreDeactivationGuard`, `BookingTheatreDeactivationGuard`) block `deleteTheatre`, `deleteAuditorium`, `deleteSection`, and `deleteSeat` (`409 Conflict`) whenever `SCHEDULED` shows, blocking bookings (`PENDING_PAYMENT`/`CONFIRMED`), or unexpired holds exist.

---

## 14. Movie, MovieRelease & Projection Deactivation Guards

- `ShowMovieDeactivationGuard`: Blocks manual deactivation (`409 Conflict`) or deletion of a `Movie` or `MovieRelease` if any `SCHEDULED` show references it OR if any blocking booking (`PENDING_PAYMENT` or `CONFIRMED`) exists even on a `COMPLETED` show.
- `ShowProjectionDeactivationGuard`: Blocks `Projection` deactivation/deletion when a `SCHEDULED` show references it, while allowing `Projection` deactivation when only `COMPLETED` shows with historical bookings exist.

---

## 15. Concurrency Control & Locking Hierarchy

All cross-entity mutations follow a strict top-down directional lock order to prevent deadlocks:

1. `User` (`FOR SHARE` / `FOR UPDATE`)
2. `Theatre` (`FOR SHARE` / `FOR UPDATE`)
3. `Auditorium` (`FOR SHARE` / `FOR UPDATE`)
4. `Section` -> `Seat` (`sectionId ASC` / `seatId ASC`)
5. `Schedule` (`FOR SHARE` / `FOR UPDATE`)
6. `Movie` -> `MovieRelease` -> `Projection` (`FOR SHARE`)
7. `Show` (`FOR SHARE` / `FOR UPDATE` / `showId ASC`)
8. `ReservationSettings` (`FOR UPDATE` during admin configuration)
9. `ShowInventory` (`seatId ASC`) -> `Booking` -> `BookingSeat` (`seatId ASC`)

Redis distributed locks and generation-token compare-and-set prevent cache stampedes and stale writes when PostgreSQL transactions modify inventory or hierarchy statuses.

---

## 16. API Reference Summary

- **Schedules (`ScheduleController`)**:
  - `POST /api/schedules`
  - `GET /api/schedules/{scheduleId}` (`getVisibleScheduleById`: owning `HOST`/`ADMIN` see all statuses on `ACTIVE` or `INACTIVE` Theatres; `CUSTOMER`/non-owning `HOST` see `ACTIVE` Schedules on `ACTIVE` Theatres only, receiving `404` otherwise)
  - `GET /api/schedules?theatreId={id}` and `GET /api/schedules/theatre/{theatreId}` (`getSchedulesByTheatre`: owning `HOST`/`ADMIN` receive all Schedule statuses via `findByTheatreId`; `CUSTOMER`/non-owning `HOST` receive only `ACTIVE` Schedules on `ACTIVE` Theatres via `findByTheatreIdAndScheduleStatus`, or `404` when the Theatre is `INACTIVE`)
  - `PUT /api/schedules/{scheduleId}`
  - `POST /api/schedules/{scheduleId}/publish`
  - `POST /api/schedules/{scheduleId}/deactivate` (`{ "mode": "MAINTENANCE" | "CANCEL_ALL_SHOWS", "cancellationReason": "..." }`)
  - `POST /api/schedules/{scheduleId}/reactivate`
  - `DELETE /api/schedules/{scheduleId}`
  - `GET /api/schedules/{scheduleId}/movie-releases` (`getVisibleMovieReleasesForSchedule`: applies the same caller visibility rules as `GET /api/schedules/{scheduleId}`) and `POST / DELETE /api/schedules/{scheduleId}/movie-releases...`
- **Shows (`ShowController`)**:
  - `POST /api/shows`, `GET /api/shows/{showId}`, `GET /api/shows?scheduleId={id}` (optional param runtime-validated non-null, delegates to `getShowsBySchedule`), `GET /api/schedules/{scheduleId}/shows`, `PUT /api/shows/{showId}`, `POST /api/shows/{showId}/cancel`, `DELETE /api/shows/{showId}` (owning `HOST` or `ADMIN`, `204 No Content`, blocked when bookings or active holds exist)
- **Pricing (`ShowPricingController`)**:
  - `GET / PUT / PATCH /api/shows/{showId}/pricing`
- **Inventory (`ShowInventoryController`)**:
  - `GET /api/shows/{showId}/inventory`
- **Holds (`HoldController`)**:
  - `POST /api/shows/{showId}/holds`: Acquire seat hold (up to 10 seats).
  - `DELETE /api/shows/{showId}/holds/{holdId}`: Explicitly release seat hold.
- **Bookings (`BookingController`)**:
  - `POST /api/shows/{showId}/bookings`: Convert held seats to a pending payment booking (up to 10 seats).
  - `GET /api/bookings/{bookingId}`: Retrieve booking details (owning customer, theatre host, or admin).
  - `PUT` / `POST /api/bookings/{bookingId}/cancel`: Cancel booking with non-blank reason `<= 100` characters (customer cutoff before show start; admin operational override).
- **Admin Reservation Settings (`ReservationSettingsController`)**:
  - `GET /api/admin/reservation-settings`: Retrieve current hold duration and payment deadline settings (`ROLE_ADMIN`).
  - `PUT /api/admin/reservation-settings`: Update settings with positive values `>= 1` (`ROLE_ADMIN`).

---

## 17. Database Schema & Startup Initializers

Verified idempotently at startup against PostgreSQL (`pg_constraint`, `pg_class`, `pg_attribute`, `pg_index`) before serving requests:

- **`ScheduleDatabaseInitializer`**:
  - `fk_schedules_theatre`, `fk_schedule_movie_release_movie_release`
  - `chk_schedules_status` (`DRAFT`, `ACTIVE`, `INACTIVE`, `EXPIRED`)
  - PostgreSQL GiST exclusion constraint `excl_schedules_theatre_daterange` via `btree_gist` (`EXCLUDE USING gist (theatre_id WITH =, daterange(from_date, to_date, '[]') WITH &&)`)
- **`BookingDatabaseInitializer`**:
  - `uk_show_section_prices_show_section`, `chk_ssp_price_positive`
  - `chk_show_inventory_status` (`AVAILABLE`, `HELD`, `BOOKED`, `INACTIVE`)
  - `chk_show_inventory_hold_metadata`
  - `chk_booking_seats_status` (`BOOKED`, `CANCELLED`)
  - Partial unique index `uk_booking_seats_active (show_id, seat_id) WHERE (seat_status = 'BOOKED')`
  - `chk_reservation_settings_hold_duration_positive` (`hold_duration_seconds > 0`)
  - `chk_reservation_settings_payment_deadline_positive` (`payment_deadline_seconds > 0`)

---

## 18. Notification Event Recording Limitation (IMPORTANT)

> [!IMPORTANT]
> **`NotificationServiceImpl` records structured `[NOTIFICATION]` application log events ONLY.**
>
> Post-commit calls (`sendBookingConfirmation`, `sendPaymentFailureNotification`, `sendRefundNotification`, `sendScheduleMaintenanceNotification`, and `sendShowCancellationNotification`) write audit-style `[NOTIFICATION]` log entries to the application logger inside `NotificationServiceImpl`.
>
> **Actual customer message delivery (email, SMS, webhooks, or push notifications) is NOT implemented** in this portfolio application and is explicitly out of scope. Integrating an external delivery provider (such as an SMTP relay, Amazon SES, or an asynchronous outbox worker) would be required before real customer notifications are delivered.

---

## 19. Automated Test Verification Strategy

- **Unit & Custom Source-Boundary Tests**:
  - Pure Mockito/JUnit unit tests verify service logic without database overhead.
  - `ArchitectureBoundaryTest` is the project's **custom source-boundary test** (not an ArchUnit test) which statically enforces strict Spring Modulith module packaging rules and prevents illegal direct cross-module package dependencies across 29 test methods.
- **Database & Redis Isolated Integration Tests**:
  - All `@SpringBootTest` suites target PostgreSQL `cineswift_test` (enforced by `TestDatabaseSafetyEnvironmentInitializer`) and Redis logical DB `1` (isolated from historical DB `0` via `TestRedisSafetyEnvironmentInitializer`).
  - Business-time decisions across Schedule, Show, Pricing, Inventory, Hold, Booking and Payment workflows use the single injected `Clock` bean (`RedisConfig`, `Asia/Kolkata` business timezone; fixed to `2026-10-10T04:30:00Z` in `src/test/resources/application.properties` via `cineswift.clock.fixed-instant`), while technical audit and observability timestamps (`@PrePersist`/`@PreUpdate`, `JwtService` token claims, HTTP error payloads, Redis lock waits, and elapsed-time metrics) retain system wall time.
  - `TestFixtureRegistry` tracks only fixtures and Redis inventory/hold keys created by each test method and removes them cleanly in foreign-key-safe order in `@AfterEach`. All test-injected Redis keys and show inventory cache entries are registered prior to insertion/eviction via `registerRedisKey`, `registerShowInventoryCache`, or `registerShowInventoryCaches`, allowing exact-key teardown while fail-closed collision guards (`isPreExistingOrUnverified`, `preExistingRedisKeys`) strictly preserve pre-existing and historical baseline keys without wildcard or flush operations.
  - Focused integration test suites for Resources 18–21:
    - `BookingSeatLifecycleIntegrationTest`: Verifies `BOOKED -> CANCELLED`, snapshot immutability, zero physical deletion, rebooking capability, and `uk_booking_seats_active` partial unique index.
    - `ReservationSettingsLifecycleIntegrationTest`: Verifies singleton initialization (600s/600s), survival on re-run, positive duration acceptance (`>= 1s`), and `IllegalStateException` on missing row.
    - `ReservationSettingsControllerTest`: Verifies role-based access control, valid updates, and rejection of invalid values (`<= 0`).
    - `HoldExpirationWorkerIntegrationTest`: Verifies complete parent hierarchy evaluation (Auditorium + Section + Seat), preservation of `BOOKED` rows, and atomic group reclamation.
    - `HoldExpirationTransactionSafetyIntegrationTest`: Verifies rollback safety, post-commit cache invalidation, booking conversion race protection, and large backlog recovery.
    - `HoldLimitIntegrationTest`: Verifies the 10-seat limit on holds.
    - `BookingCancellationCutoffIntegrationTest`: Verifies customer cutoff before show start, admin operational override, and service-layer reason length boundaries (1-char, 100-char, 101-char rejection, blank rejection).
    - `BookingCancellationControllerIntegrationTest`: Verifies HTTP controller boundaries for cancellation reason (1-char, 100-char accepted HTTP 200; 101-char, blank, missing rejected HTTP 400 for both CUSTOMER and ADMIN via PUT and POST).
    - `HoldExpirationSchedulingIntegrationTest`: Verifies exact expiry-time task dispatch, rollback isolation, post-commit scheduling failure tolerance, recurring scan recovery, and multi-batch startup backlog drain.
    - `BookingConversionExpirationEvictionTest`: Verifies eviction and rejection of expired holds during booking conversion.
    - `BookingLockOrderConcurrencyIntegrationTest`: Verifies deadlock-free concurrent booking conversions.

---

## 20. Security, Environment Configuration & Production Safeguards

- **Authentication & Passwords**: Stateless Spring Security OAuth2 resource server using HMAC-SHA256 (`HS256`) JWTs (`JwtConfig` / `JwtService`) backed by database-verified account status & `auth_version` checks (`DatabaseBackedJwtAuthenticationConverter`) and `BCryptPasswordEncoder` password hashing.
- **Credential Defaults & Production Enforcement**:
  - Local development (`src/main/resources/application.properties`) provides convenient `${ENV_VAR:default}` fallbacks for `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`, `CINESWIFT_ADMIN_EMAIL`, and `CINESWIFT_ADMIN_PASSWORD`.
  - Under `prod` / `production` active profiles (`src/main/resources/application-prod.properties`, `ProductionSecurityEnvironmentInitializer`, and `JwtConfig.jwtSecretKey`), insecure defaults and missing secrets abort startup cleanly before `DataSource` or user seeding initialization without logging secret values.
- **Administrator Bootstrap & Demo Seeding (`UserDataInitializer`)**:
  - Idempotently creates the configured `ADMIN` user when absent without overwriting existing records or tolerating non-`ADMIN` collisions on the admin email.
  - Seeds demonstration customer accounts (`demo@cineswift.com`, `disabled@cineswift.com`, `suspended@cineswift.com`) only in permitted development/test configurations (`default`, `dev`, `local`, `test` with `cineswift.demo-users.enabled=true`), skipping them in `prod`, `production`, and other environments.
- **Ticket Verification & Test Execution**:
  - Newly issued tickets receive `"TKT-" + 32 uppercase hex` identifiers (36 characters total, `UUID.randomUUID().toString().replace("-", "").toUpperCase(Locale.ROOT)`) stored in `VARCHAR(36)` with unique constraint `uk_tickets_number`, QR PDF payloads (`CINESWIFT:TKT=...`), and public verification at `GET /api/tickets/{ticketNumber}/verify` (preserving full lookup/verification compatibility for existing legacy 12-hex identifiers).
  - Run full verification cleanly with `.\mvnw.cmd clean test` (uses dedicated `cineswift_test` PostgreSQL DB and Redis DB `1`).

---

## 21. Payment, Simulation, Ticket & Notification Architecture (Resources 22–25 & 27)

### 21.1 Resource 22 — Payment
- **Customer-Only Initiation**: `POST /api/payments` is restricted to `CUSTOMER` role (`hasRole('CUSTOMER')`). Customers can only initiate payments for their own pending bookings.
- **Dual-Source Idempotency Validation**: Both `Idempotency-Key` header and JSON body `idempotencyKey` are validated (whitespace-trimmed, maximum 64 characters, must not conflict if both provided). Replays with identical key return the existing payment idempotently. Conflicting keys or reused keys for different bookings return `409 Conflict`.
- **Attempt Tracking & Audit Separation**: Tracks `automaticRefundAttempts` (limit 3), `manualRefundAttempts`, `lastRefundAttemptAt`, `lastRefundFailureReason`, and `lastAdminRefundUserId`. Customer-facing `PaymentResponse` strictly redacts internal refund failure details and admin user IDs to ensure privacy.
- **Late-Success Consolidated Refunds**: If a payment succeeds after a booking has already expired or been cancelled, `appliedToBooking` remains `false`, `refundStatus` is transitioned to `REQUIRED`, and consolidated immediate refund attempt 1 is executed synchronously.

### 21.2 Resource 23 — Mock Payment Simulation
- **Non-Production Environment Gate**: Active only when neither `prod` nor `production` profiles are enabled (`@Profile("!prod & !production")`).
- **Role-Based Access Control**: `POST /api/payments/{id}/simulate` is restricted to `CUSTOMER` (owner only) and `ADMIN` (`hasAnyRole('CUSTOMER', 'ADMIN')`). `HOST` tokens are rejected with `403 Forbidden`.
- **Terminal State Safety**: Same terminal state outcome is idempotent. Conflicting terminal state transitions (e.g. attempting to simulate `SUCCESS` after already reaching `FAILED`) return `409 Conflict`.
- **Input Validation**: Simulation failure reason constrained to maximum 255 characters (`@Size(max = 255)`).

### 21.3 Resource 24 — Ticket
- **Ticket Key Generation**: Formatted as `"TKT-"` prefix + 32 uppercase hex characters (`UUID` without hyphens), total 36 characters matching `^TKT-[0-9A-F]{32}$`. Stored in PostgreSQL `VARCHAR(36)` with unique index `uk_tickets_number`.
- **Legacy Backward Compatibility**: Existing legacy 12-char ticket keys (e.g. `TKT-ABCDEF123456`) remain fully verifiable and readable.
- **Unauthenticated Public QR Verification**: `GET /api/tickets/{ticketNumber}/verify` is publicly accessible without credentials (`permitAll()`). Returns show reference, movie title, auditorium, theatre name, show date/time, and seat labels. Exposes zero customer PII (no customer name, email, phone, user ID, or payment amount).
- **Show Status Dependency**: Returns `valid = false` when show is `COMPLETED` or `CANCELLED` (and reports status `CANCELLED`). Preserves `valid = true` if parent theatre or auditorium status changes to `INACTIVE` or schedule enters `MAINTENANCE` while show remains `SCHEDULED`.

### 21.4 Resource 25 — Notifications
- **Log-Only Implementation**: Internal service producing structured `[NOTIFICATION]` application log events after database transaction commits (`TransactionSynchronizationManager.afterCommit`). No external network SMS/email gateways are used.
- **11-Event Matrix Governance**:
  - **7 Emitted Events**: Booking Confirmed, Payment Failed, Refund Completed, Admin Booking Cancellation, Booking Payment Deadline Expired, Show Cancellation, Schedule Maintenance.
  - **4 Suppressed Events**: Customer-Initiated Booking Cancellation, Hold Expiration, Pending Payment Initiation, Standalone Payment Expiration.
  - **Rollback Guarantee**: Events are registered with Spring's `afterCommit` hook, guaranteeing zero notification logs if the transaction aborts.

### 21.5 Resource 27 (Supporting) — Refund Recovery Worker & Admin Retry
- **3-Attempt Recovery Limit**: Automatic recovery attempts 2 and 3 are handled by `PaymentRefundRecoveryWorker`. After 3 failed attempts, payment is transitioned to `refundStatus = FAILED` and excluded from automated recovery.
- **Concurrency & Starvation Safety**: Recovery queries use native SQL with `FOR UPDATE SKIP LOCKED`, deterministic `ORDER BY payment_id ASC`, and bounded batch processing (batch size 50).
- **Admin Manual Retry**: `POST /api/admin/payments/{paymentId}/refund/retry` allows `ADMIN` users to retry failed refunds, recording `manualRefundAttempts`, `lastAdminRefundUserId`, and `lastRefundAttemptAt` under pessimistic row lock.

---

## 22. Cloudinary Movie Poster Storage Integration

### 22.1 Endpoints & RBAC
- **Admin Multipart Upload**: `POST /api/movies/{id}/posters` consumes `multipart/form-data` with form field `file`. Requires `ROLE_ADMIN`. Uploads image to Cloudinary, stores metadata, and returns `AdminMoviePosterResponse` with HTTP `201 Created`.
- **Admin Multipart Replacement**: `PUT /api/movies/{id}/posters/{posterId}` consumes `multipart/form-data` with form field `file`. Requires `ROLE_ADMIN`. Replaces image on Cloudinary, updates DB metadata, and schedules old remote asset deletion post-commit (HTTP `200 OK`).
- **Admin Poster Deletion**: `DELETE /api/movies/{id}/posters/{posterId}` requires `ROLE_ADMIN`. Deletes poster DB record and schedules remote Cloudinary asset deletion post-commit (HTTP `204 No Content`).
- **Admin Poster Listing**: `GET /api/movies/{id}/posters` requires `ROLE_ADMIN`. Returns list of `AdminMoviePosterResponse` with internal Cloudinary metadata (HTTP `200 OK`).
- **Security Route Precedence**: In `SecurityConfig`, `/api/movies/*/posters` and `/api/movies/*/posters/**` matchers are declared strictly before public `GET /api/movies/**` matchers to ensure unauthenticated requests receive `401 Unauthorized` and unauthorized non-admin roles receive `403 Forbidden`.

### 22.2 Image Validation & Decompression Bomb Protection
- **Hard Size Boundary**: 5 MB (`5 * 1024 * 1024` bytes) enforced in `ImageValidator` and Spring multipart properties (`spring.servlet.multipart.max-file-size=5MB`, `max-request-size=10MB`).
- **Magic Byte Content Verification**: Direct byte inspections on stream header:
  - JPEG: `FF D8 FF`
  - PNG: `89 50 4E 47 0D 0A 1A 0A`
  - SVG, WebP, GIF, BMP, TIFF, executables, and empty files are strictly rejected with HTTP `400 Bad Request`.
- **Dimension & Decompression Bomb Defense**:
  - Maximum dimension limit: width and height must not exceed 10,000 pixels.
  - Bounded subsampling decode: uses `sample = Math.max(1, (maxDim + 255) / 256)` to ensure that preview raster decoding never allocates memory exceeding 512x512 pixels, completely neutralizing decompression bomb attacks.

### 22.3 Architecture, Transaction Boundaries & Rollback Compensation
- **Strict Separation of Concerns**:
  - `MoviePosterServiceImpl`: Non-transactional orchestrator. Handles image validation, pre-DB Cloudinary upload, compensating rollback deletion on failure, and post-commit cleanup.
  - `MoviePosterPersistenceService`: Spring-managed transactional service (`@Transactional(propagation = Propagation.REQUIRES_NEW)`) with `@Lock(LockModeType.PESSIMISTIC_WRITE)` for concurrency safety.
- **Zero Remote HTTP Calls Inside DB Transactions**: Remote Cloudinary upload and delete calls never execute inside active PostgreSQL transactions.
- **Compensating Rollback Cleanup**: If database persistence fails or transaction aborts after Cloudinary upload, a compensating remote deletion is executed immediately to eliminate orphaned assets.
- **Post-Commit Remote Cleanup**: Old or deleted Cloudinary assets are deleted remotely strictly after DB commit via `TransactionSynchronizationManager.registerSynchronization(afterCommit)`. Remote cleanup failures log warnings without rolling back committed database transactions.

### 22.4 Cloudinary Disabled Safeguard Matrix (Fail-Fast 503) & Configuration Behavior
- **Configuration Contract**:
  - `enabled=false` (regardless of credential presence): Application boots normally; `DisabledCloudinaryStorageClient` is registered; write operations fail fast with HTTP 503 `ServiceUnavailableException`.
  - `enabled=true` with all credentials (`cloud-name`, `api-key`, `api-secret` non-blank): Application boots normally; `RealCloudinaryStorageClient` is registered.
  - `enabled=true` with any credential missing or blank: Application startup aborts with `IllegalStateException` (never silently disabled).
- **Disabled Mode Operations**: When Cloudinary is disabled (`cineswift.poster.cloudinary.enabled=false`):
- **Upload / Replace**: Fails immediately with HTTP `503 Service Unavailable`.
- **Delete Cloudinary Poster**: Fails immediately with HTTP `503 Service Unavailable` before any database modification.
- **Delete External URL Poster**: Permitted without Cloudinary.
- **Legacy Movie Update Removing Cloudinary Posters**: Fails immediately with HTTP `503 Service Unavailable` before modifying movie records.
- **Movie Deletion Containing Cloudinary Posters**: Fails immediately with HTTP `503 Service Unavailable` before deleting the movie.
- **Movie Deletion Containing Only External Posters**: Permitted.
- **Poster Listing & Public Movie Reads**: Unaffected; serve cached/stored URLs normally.

### 22.5 Backward Compatibility & Schema Evolution
- **Public & Customer Reads**: `GET /api/movies/{id}` and `GET /api/movies` continue returning `MovieResponse.posterUrls` (`LinkedHashSet<String>`) in deterministic `posterId ASC` order. Internal Cloudinary identifiers (`publicId`, `assetId`, `format`, `bytes`, `dimensions`) are strictly kept off public responses.
- **Legacy Input Support**: `POST /api/movies` and `PUT /api/movies/{id}` continue accepting `posterUrls: List<String>` of external URLs. Whitelist validation is applied only to newly introduced URLs, preventing spurious failures on existing URLs.
- **Pre-JPA Database Migration (`MoviePreJpaDatabaseMigrator`)**:
  - Automatically migrates `movie_posters` from an element collection table to a dedicated entity table.
  - Adds identity column `poster_id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY`.
  - Safely syncs sequence via `pg_get_serial_sequence` with ceiling `setval`.
  - Widens `poster_url` to `TEXT` and preserves all existing rows.
  - Adds nullable metadata columns (`public_id`, `asset_id`, `format`, `bytes`, `width`, `height`).
  - Creates partial unique indexes `uk_movie_posters_public_id` and `uk_movie_posters_asset_id` (`WHERE column IS NOT NULL`).
  - Replaces non-cascade foreign keys with `fk_movie_posters_movie ON DELETE CASCADE`.

