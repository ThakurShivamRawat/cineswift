package com.cineswift.theatre;

import com.cineswift.theatre.api.dto.AuditoriumResponse;
import com.cineswift.theatre.api.dto.SeatResponse;
import com.cineswift.theatre.api.dto.SectionResponse;
import com.cineswift.theatre.api.dto.TheatreManagementResponse;
import com.cineswift.theatre.api.dto.TheatrePublicResponse;
import com.cineswift.theatre.api.model.TheatreStatus;
import com.cineswift.theatre.internal.mapper.AuditoriumMapper;
import com.cineswift.theatre.internal.mapper.SeatMapper;
import com.cineswift.theatre.internal.mapper.SectionMapper;
import com.cineswift.theatre.internal.mapper.TheatreMapper;
import com.cineswift.theatre.internal.model.Auditorium;
import com.cineswift.theatre.internal.model.Seat;
import com.cineswift.theatre.internal.model.Section;
import com.cineswift.theatre.internal.model.Theatre;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TheatreMapperTest {

    private final TheatreMapper theatreMapper = Mappers.getMapper(TheatreMapper.class);
    private final AuditoriumMapper auditoriumMapper = Mappers.getMapper(AuditoriumMapper.class);
    private final SectionMapper sectionMapper = Mappers.getMapper(SectionMapper.class);
    private final SeatMapper seatMapper = Mappers.getMapper(SeatMapper.class);

    @Test
    @DisplayName("TheatreMapper maps Theatre to TheatrePublicResponse and TheatreManagementResponse")
    void testTheatreMapping() {
        Theatre theatre = Theatre.builder()
                .theatreId(10L)
                .ownerUserId(5L)
                .theatreName("Grand Cinema")
                .theatreLatitude(12.9716)
                .theatreLongitude(77.5946)
                .theatreStatus(TheatreStatus.ACTIVE)
                .addressLine("MG Road")
                .locality("Central")
                .city("Bangalore")
                .state("Karnataka")
                .pincode("560001")
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();

        TheatrePublicResponse pub = theatreMapper.toPublicResponse(theatre);
        assertThat(pub.getTheatreId()).isEqualTo(10L);
        assertThat(pub.getTheatreName()).isEqualTo("Grand Cinema");
        assertThat(pub.getCity()).isEqualTo("Bangalore");

        TheatreManagementResponse mgmt = theatreMapper.toManagementResponse(theatre);
        assertThat(mgmt.getTheatreId()).isEqualTo(10L);
        assertThat(mgmt.getOwnerUserId()).isEqualTo(5L);
        assertThat(mgmt.getTheatreStatus()).isEqualTo(TheatreStatus.ACTIVE);

        List<TheatrePublicResponse> pubList = theatreMapper.toPublicResponseList(List.of(theatre));
        assertThat(pubList).hasSize(1);
    }

    @Test
    @DisplayName("AuditoriumMapper maps Auditorium with theatreId correctly")
    void testAuditoriumMapping() {
        Theatre theatre = Theatre.builder().theatreId(10L).build();
        Auditorium auditorium = Auditorium.builder()
                .auditoriumId(20L)
                .theatre(theatre)
                .auditoriumName("Screen 1")
                .rows(10)
                .columns(15)
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();

        AuditoriumResponse res = auditoriumMapper.toResponse(auditorium);
        assertThat(res.getAuditoriumId()).isEqualTo(20L);
        assertThat(res.getTheatreId()).isEqualTo(10L);
        assertThat(res.getAuditoriumName()).isEqualTo("Screen 1");
        assertThat(res.getRows()).isEqualTo(10);
        assertThat(res.getColumns()).isEqualTo(15);
    }

    @Test
    @DisplayName("SectionMapper and SeatMapper correctly map entities to DTOs")
    void testSectionAndSeatMapping() {
        Auditorium auditorium = Auditorium.builder().auditoriumId(20L).build();
        Section section = Section.builder()
                .sectionId(30L)
                .auditorium(auditorium)
                .sectionName("Gold")
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();

        SectionResponse secRes = sectionMapper.toResponse(section);
        assertThat(secRes.getSectionId()).isEqualTo(30L);
        assertThat(secRes.getAuditoriumId()).isEqualTo(20L);
        assertThat(secRes.getSectionName()).isEqualTo("Gold");

        Seat seat = Seat.builder()
                .seatId(40L)
                .section(section)
                .rowName("A")
                .seatPosition(1)
                .gridRow(0)
                .gridCol(0)
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();

        SeatResponse seatRes = seatMapper.toResponse(seat);
        assertThat(seatRes.getSeatId()).isEqualTo(40L);
        assertThat(seatRes.getSectionId()).isEqualTo(30L);
        assertThat(seatRes.getRowName()).isEqualTo("A");
        assertThat(seatRes.getSeatPosition()).isEqualTo(1);
    }
}

