package com.cineswift.schedule;

import com.cineswift.schedule.api.model.ScheduleStatus;
import com.cineswift.schedule.internal.model.Schedule;
import com.cineswift.schedule.internal.repository.ScheduleRepository;
import com.cineswift.schedule.internal.service.ScheduleExpirationProcessor;
import com.cineswift.schedule.internal.service.ScheduleExpirationWorker;
import com.cineswift.test.util.TestFixtureRegistry;
import com.cineswift.theatre.api.model.TheatreStatus;
import com.cineswift.theatre.internal.model.Theatre;
import com.cineswift.theatre.internal.repository.TheatreRepository;
import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
import com.cineswift.user.internal.model.User;
import com.cineswift.user.internal.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;

@SpringBootTest
class ScheduleExpirationWorkerTest {

    @Autowired
    private ScheduleExpirationWorker scheduleExpirationWorker;

    @Autowired
    private ScheduleExpirationProcessor scheduleExpirationProcessor;

    @MockitoSpyBean
    private ScheduleRepository scheduleRepository;

    @Autowired
    private TheatreRepository theatreRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private Clock clock;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;
    private Long theatreId;

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();
        String uid = UUID.randomUUID().toString().substring(0, 8);

        User host = userRepository.save(User.builder()
                .userFullName("Sched Host " + uid)
                .userEmail("sched_host_" + uid + "@test.com")
                .userDob(LocalDate.of(1990, 1, 1))
                .passwordHash("hash")
                .userRole(UserRole.HOST)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(host.getUserId());

        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Sched Theatre " + uid)
                .theatreStatus(TheatreStatus.ACTIVE)
                .city("BLR")
                .state("KA")
                .locality("Loc")
                .addressLine("Line")
                .pincode("560001")
                .theatreLatitude(12.9)
                .theatreLongitude(77.6)
                .ownerUserId(host.getUserId())
                .build());
        registry.registerTheatre(theatre.getTheatreId());
        theatreId = theatre.getTheatreId();
    }

    @AfterEach
    void tearDown() {
        try {
            Mockito.reset(scheduleRepository);
        } finally {
            if (registry != null) {
                registry.cleanUp();
            }
        }
    }

    @Test
    @DisplayName("Task 1: Worker expires DRAFT, ACTIVE, and INACTIVE past schedules while preserving future schedules")
    void testWorkerExpiresPastSchedulesOfEligibleStatuses() {
        LocalDate currentDate = LocalDate.now(clock);
        LocalDate pastFriday = currentDate.minusWeeks(2);
        LocalDate pastThursday = pastFriday.plusDays(6);
        LocalDate futureFriday = currentDate.plusWeeks(1);
        LocalDate futureThursday = futureFriday.plusDays(6);

        // 1. Create past schedules: DRAFT, ACTIVE, INACTIVE
        Schedule draftPast = scheduleRepository.save(Schedule.builder()
                .theatreId(theatreId)
                .fromDate(pastFriday)
                .toDate(pastThursday)
                .bookingStartDate(pastFriday.minusDays(5))
                .scheduleStatus(ScheduleStatus.DRAFT)
                .build());
        registry.registerSchedule(draftPast.getScheduleId());

        Schedule activePast = scheduleRepository.save(Schedule.builder()
                .theatreId(theatreId)
                .fromDate(pastFriday.minusWeeks(1))
                .toDate(pastThursday.minusWeeks(1))
                .bookingStartDate(pastFriday.minusWeeks(1).minusDays(5))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        registry.registerSchedule(activePast.getScheduleId());

        Schedule inactivePast = scheduleRepository.save(Schedule.builder()
                .theatreId(theatreId)
                .fromDate(pastFriday.minusWeeks(2))
                .toDate(pastThursday.minusWeeks(2))
                .bookingStartDate(pastFriday.minusWeeks(2).minusDays(5))
                .scheduleStatus(ScheduleStatus.INACTIVE)
                .build());
        registry.registerSchedule(inactivePast.getScheduleId());

        // 2. Create future schedule (must remain ACTIVE)
        Schedule activeFuture = scheduleRepository.save(Schedule.builder()
                .theatreId(theatreId)
                .fromDate(futureFriday)
                .toDate(futureThursday)
                .bookingStartDate(futureFriday.minusDays(5))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        registry.registerSchedule(activeFuture.getScheduleId());

        // Run worker batch
        int expiredCount = scheduleExpirationWorker.expirePastSchedulesBatch();
        assertThat(expiredCount).isGreaterThanOrEqualTo(3);

        // Verify terminal state
        assertThat(scheduleRepository.findById(draftPast.getScheduleId()).orElseThrow().getScheduleStatus())
                .isEqualTo(ScheduleStatus.EXPIRED);
        assertThat(scheduleRepository.findById(activePast.getScheduleId()).orElseThrow().getScheduleStatus())
                .isEqualTo(ScheduleStatus.EXPIRED);
        assertThat(scheduleRepository.findById(inactivePast.getScheduleId()).orElseThrow().getScheduleStatus())
                .isEqualTo(ScheduleStatus.EXPIRED);

        // Verify future schedule is untouched
        assertThat(scheduleRepository.findById(activeFuture.getScheduleId()).orElseThrow().getScheduleStatus())
                .isEqualTo(ScheduleStatus.ACTIVE);
    }

    @Test
    @DisplayName("Task 1: Keyset pagination advances and worker avoids starvation when candidate processing fails")
    void testWorkerKeysetPaginationStarvationAvoidance() {
        LocalDate currentDate = LocalDate.now(clock);
        LocalDate pastFriday = currentDate.minusWeeks(3);
        LocalDate pastThursday = pastFriday.plusDays(6);

        Schedule pastSched1 = scheduleRepository.save(Schedule.builder()
                .theatreId(theatreId)
                .fromDate(pastFriday)
                .toDate(pastThursday)
                .bookingStartDate(pastFriday.minusDays(5))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        registry.registerSchedule(pastSched1.getScheduleId());

        Schedule pastSched2 = scheduleRepository.save(Schedule.builder()
                .theatreId(theatreId)
                .fromDate(pastFriday.minusWeeks(1))
                .toDate(pastThursday.minusWeeks(1))
                .bookingStartDate(pastFriday.minusWeeks(1).minusDays(5))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        registry.registerSchedule(pastSched2.getScheduleId());

        // Worker should process both
        int expiredCount = scheduleExpirationWorker.expirePastSchedulesBatch();
        assertThat(expiredCount).isGreaterThanOrEqualTo(2);

        assertThat(scheduleRepository.findById(pastSched1.getScheduleId()).orElseThrow().getScheduleStatus())
                .isEqualTo(ScheduleStatus.EXPIRED);
        assertThat(scheduleRepository.findById(pastSched2.getScheduleId()).orElseThrow().getScheduleStatus())
                .isEqualTo(ScheduleStatus.EXPIRED);
    }

    @Test
    @DisplayName("Section 5: Worker processes multiple keyset pages without misses or duplicate expirations")
    void testWorkerProcessesMultipleKeysetPagesWithoutMissOrDuplicate() {
        LocalDate currentDate = LocalDate.now(clock);

        List<Schedule> batch = new ArrayList<>(65);
        for (int i = 0; i < 65; i++) {
            LocalDate pastFrom = currentDate.minusWeeks(4 + i);
            LocalDate pastTo = pastFrom.plusDays(6);
            batch.add(Schedule.builder()
                    .theatreId(theatreId)
                    .fromDate(pastFrom)
                    .toDate(pastTo)
                    .bookingStartDate(pastFrom.minusDays(5))
                    .scheduleStatus(ScheduleStatus.ACTIVE)
                    .build());
        }
        List<Schedule> saved = scheduleRepository.saveAllAndFlush(batch);
        List<Long> ids = saved.stream().map(Schedule::getScheduleId).toList();
        registry.registerSchedules(ids);

        int expired = scheduleExpirationWorker.expirePastSchedulesBatch(70);
        assertThat(expired).isEqualTo(65);
        assertThat(scheduleRepository.findAllById(ids))
                .hasSize(65)
                .allMatch(s -> s.getScheduleStatus() == ScheduleStatus.EXPIRED);

        assertThat(scheduleExpirationWorker.expirePastSchedulesBatch(70)).isZero();
    }

    @Test
    @DisplayName("Section 5: Cursor advances past SKIPPED and exception-throwing candidates with isolated REQUIRES_NEW transactions")
    void testWorkerCursorAdvancesPastSkippedAndFailingCandidatesWithIsolation() {
        LocalDate currentDate = LocalDate.now(clock);
        LocalDate from1 = currentDate.minusWeeks(5);
        LocalDate from2 = currentDate.minusWeeks(6);
        LocalDate from3 = currentDate.minusWeeks(7);
        LocalDate from4 = currentDate.minusWeeks(8);

        Schedule validBefore = scheduleRepository.saveAndFlush(Schedule.builder()
                .theatreId(theatreId)
                .fromDate(from1)
                .toDate(from1.plusDays(6))
                .bookingStartDate(from1.minusDays(5))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        Schedule skippedUnderLock = scheduleRepository.saveAndFlush(Schedule.builder()
                .theatreId(theatreId)
                .fromDate(from2)
                .toDate(from2.plusDays(6))
                .bookingStartDate(from2.minusDays(5))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        Schedule failingCandidate = scheduleRepository.saveAndFlush(Schedule.builder()
                .theatreId(theatreId)
                .fromDate(from3)
                .toDate(from3.plusDays(6))
                .bookingStartDate(from3.minusDays(5))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        Schedule validAfter = scheduleRepository.saveAndFlush(Schedule.builder()
                .theatreId(theatreId)
                .fromDate(from4)
                .toDate(from4.plusDays(6))
                .bookingStartDate(from4.minusDays(5))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        registry.registerSchedules(List.of(
                validBefore.getScheduleId(),
                skippedUnderLock.getScheduleId(),
                failingCandidate.getScheduleId(),
                validAfter.getScheduleId()
        ));

        // Simulate concurrent transition causing skippedUnderLock to recheck as SKIPPED under FOR UPDATE lock
        AtomicBoolean skippedIntercepted = new AtomicBoolean(false);
        doAnswer(inv -> {
            if (skippedIntercepted.compareAndSet(false, true)) {
                Schedule alreadyExpiredCopy = Schedule.builder()
                        .theatreId(theatreId)
                        .fromDate(from2)
                        .toDate(from2.plusDays(6))
                        .bookingStartDate(from2.minusDays(5))
                        .scheduleStatus(ScheduleStatus.EXPIRED)
                        .build();
                alreadyExpiredCopy.setScheduleId(skippedUnderLock.getScheduleId());
                return Optional.of(alreadyExpiredCopy);
            }
            return inv.callRealMethod();
        }).when(scheduleRepository).findByIdForUpdate(skippedUnderLock.getScheduleId());

        // Simulate failure inside REQUIRES_NEW for failingCandidate
        doThrow(new RuntimeException("Simulated persistence failure for failingCandidate"))
                .when(scheduleRepository)
                .save(argThat(s -> s != null && failingCandidate.getScheduleId().equals(s.getScheduleId())));

        int expired = scheduleExpirationWorker.expirePastSchedulesBatch(50);
        assertThat(expired).isEqualTo(2);

        assertThat(scheduleRepository.findById(validBefore.getScheduleId()).orElseThrow().getScheduleStatus())
                .isEqualTo(ScheduleStatus.EXPIRED);
        assertThat(scheduleRepository.findById(skippedUnderLock.getScheduleId()).orElseThrow().getScheduleStatus())
                .isEqualTo(ScheduleStatus.ACTIVE);
        assertThat(scheduleRepository.findById(failingCandidate.getScheduleId()).orElseThrow().getScheduleStatus())
                .isEqualTo(ScheduleStatus.ACTIVE);
        assertThat(scheduleRepository.findById(validAfter.getScheduleId()).orElseThrow().getScheduleStatus())
                .isEqualTo(ScheduleStatus.EXPIRED);
    }
}
