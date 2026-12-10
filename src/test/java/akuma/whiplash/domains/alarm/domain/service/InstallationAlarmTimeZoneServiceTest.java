package akuma.whiplash.domains.alarm.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import akuma.whiplash.domains.alarm.domain.util.AlarmScheduleCalculator;
import akuma.whiplash.domains.alarm.persistence.entity.AlarmEntity;
import akuma.whiplash.domains.alarm.persistence.entity.AlarmOccurrenceEntity;
import akuma.whiplash.domains.alarm.persistence.repository.AlarmOccurrenceRepository;
import akuma.whiplash.domains.device.persistence.entity.DeviceEntity;
import akuma.whiplash.domains.device.persistence.repository.DeviceRepository;
import akuma.whiplash.global.util.date.TimeProvider;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class InstallationAlarmTimeZoneServiceTest {

    @Mock private DeviceRepository devices;
    @Mock private AlarmOccurrenceRepository occurrences;
    @Mock private TimeProvider timeProvider;

    @InjectMocks private InstallationAlarmTimeZoneService service;

    @Test
    @DisplayName("회원 로그인 시간대가 바뀌면 설치와 예정 회차 시간대를 함께 갱신한다")
    void updateTimeZoneIfRegistered_reschedulesUpcomingOccurrences() {
        UUID deviceId = UUID.randomUUID();
        LocalDateTime now = LocalDateTime.of(2026, 6, 1, 0, 0);
        LocalDate occurrenceDate = LocalDate.of(2026, 6, 3);
        LocalTime occurrenceTime = LocalTime.of(7, 0);
        LocalDateTime oldSchedule = AlarmScheduleCalculator.toDefaultZoneLocalDateTime(
            occurrenceDate, occurrenceTime, ZoneId.of("Asia/Seoul"));
        DeviceEntity device = DeviceEntity.builder()
            .id(10L)
            .deviceId(deviceId)
            .timeZone("Asia/Seoul")
            .build();
        AlarmEntity alarm = AlarmEntity.builder().id(20L).nextScheduledTime(oldSchedule).build();
        AlarmOccurrenceEntity occurrence = AlarmOccurrenceEntity.builder()
            .alarm(alarm)
            .occurrenceDate(occurrenceDate)
            .occurrenceTime(occurrenceTime)
            .scheduledAt(oldSchedule)
            .build();
        ZoneId newZone = ZoneId.of("America/Los_Angeles");

        when(devices.findByDeviceIdForUpdate(deviceId)).thenReturn(Optional.of(device));
        when(timeProvider.now()).thenReturn(now);
        when(occurrences.findUpcomingForTimeZoneChange(device.getId(), now)).thenReturn(List.of(occurrence));

        boolean updated = service.updateTimeZoneIfRegistered(deviceId, newZone);

        assertThat(updated).isTrue();
        assertThat(device.getTimeZone()).isEqualTo(newZone.getId());
        LocalDateTime expectedSchedule = AlarmScheduleCalculator.toDefaultZoneLocalDateTime(
            occurrenceDate, occurrenceTime, newZone);
        assertThat(occurrence.getScheduledAt()).isEqualTo(expectedSchedule);
        assertThat(alarm.getNextScheduledTime()).isEqualTo(expectedSchedule);
        verify(occurrences).findUpcomingForTimeZoneChange(device.getId(), now);
    }

    @Test
    @DisplayName("아직 설치 등록 전이면 시간대 동기화 없이 로그인 흐름을 유지한다")
    void updateTimeZoneIfRegistered_returnsFalseWhenMissing() {
        UUID deviceId = UUID.randomUUID();
        when(devices.findByDeviceIdForUpdate(deviceId)).thenReturn(Optional.empty());

        assertThat(service.updateTimeZoneIfRegistered(deviceId, ZoneId.of("Asia/Seoul"))).isFalse();
    }
}
