package akuma.whiplash.domains.alarm.domain.service;

import static akuma.whiplash.domains.auth.exception.AuthErrorCode.INVALID_TOKEN;

import akuma.whiplash.domains.alarm.domain.util.AlarmScheduleCalculator;
import akuma.whiplash.domains.alarm.persistence.entity.AlarmEntity;
import akuma.whiplash.domains.alarm.persistence.entity.AlarmOccurrenceEntity;
import akuma.whiplash.domains.alarm.persistence.repository.AlarmOccurrenceRepository;
import akuma.whiplash.domains.device.persistence.entity.DeviceEntity;
import akuma.whiplash.domains.device.persistence.repository.DeviceRepository;
import akuma.whiplash.global.exception.ApplicationException;
import akuma.whiplash.global.util.date.TimeProvider;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class InstallationAlarmTimeZoneService {

    private final DeviceRepository devices;
    private final AlarmOccurrenceRepository occurrences;
    private final TimeProvider timeProvider;

    @Transactional
    public DeviceEntity getDeviceInTimeZone(UUID deviceId, ZoneId zone) {
        DeviceEntity device = devices.findByDeviceIdForUpdate(deviceId)
            .orElseThrow(() -> ApplicationException.from(INVALID_TOKEN));
        return updateDeviceTimeZone(device, zone);
    }

    @Transactional
    public boolean updateTimeZoneIfRegistered(UUID deviceId, ZoneId zone) {
        return devices.findByDeviceIdForUpdate(deviceId)
            .map(device -> {
                updateDeviceTimeZone(device, zone);
                return true;
            })
            .orElse(false);
    }

    private DeviceEntity updateDeviceTimeZone(DeviceEntity device, ZoneId zone) {
        if (zone.getId().equals(device.getTimeZone())) {
            return device;
        }
        if (device.getTimeZone() != null) {
            for (AlarmOccurrenceEntity occurrence : occurrences.findUpcomingForTimeZoneChange(device.getId(), timeProvider.now())) {
                AlarmEntity alarm = occurrence.getAlarm();
                LocalDateTime scheduledAt = AlarmScheduleCalculator.toDefaultZoneLocalDateTime(
                    occurrence.getOccurrenceDate(), occurrence.getOccurrenceTime(), zone);
                if (occurrence.getScheduledAt().equals(alarm.getNextScheduledTime())) {
                    alarm.updateNextScheduledTime(scheduledAt);
                }
                occurrence.reschedule(scheduledAt);
            }
        }
        device.updateTimeZone(zone.getId());
        return device;
    }
}
