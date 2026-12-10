package akuma.whiplash.domains.alarm.application.mapper;

import akuma.whiplash.domains.alarm.application.dto.request.AlarmRegisterRequest;
import akuma.whiplash.domains.alarm.application.dto.response.AlarmCheckinResponse;
import akuma.whiplash.domains.alarm.application.dto.response.AlarmDeactivationResponse;
import akuma.whiplash.domains.alarm.application.dto.response.AlarmAdSessionCreateResponse;
import akuma.whiplash.domains.alarm.application.dto.response.AlarmSyncItemDto;
import akuma.whiplash.domains.alarm.application.dto.response.AlarmSyncResponse;
import akuma.whiplash.domains.alarm.application.dto.response.CreateAlarmResponse;
import akuma.whiplash.domains.alarm.application.dto.response.NextOccurrenceResponse;
import akuma.whiplash.domains.alarm.application.dto.response.AlarmPreviewDto;
import akuma.whiplash.domains.alarm.domain.constant.DeactivateType;
import akuma.whiplash.domains.alarm.domain.constant.DeactivationResult;
import akuma.whiplash.domains.alarm.domain.constant.AlarmStatus;
import akuma.whiplash.domains.alarm.domain.constant.LocationSource;
import akuma.whiplash.domains.alarm.domain.constant.DeleteType;
import akuma.whiplash.domains.alarm.domain.constant.OccurrenceStatus;
import akuma.whiplash.domains.alarm.domain.constant.SoundType;
import akuma.whiplash.domains.alarm.domain.constant.Weekday;
import akuma.whiplash.domains.alarm.domain.util.AlarmScheduleCalculator;
import akuma.whiplash.domains.alarm.persistence.entity.AlarmDeleteLogEntity;
import akuma.whiplash.domains.alarm.persistence.entity.AlarmEntity;
import akuma.whiplash.domains.alarm.persistence.entity.AlarmDeactivationLogEntity;
import akuma.whiplash.domains.alarm.persistence.entity.AlarmOccurrenceEntity;
import akuma.whiplash.domains.ad.persistence.entity.AdSessionEntity;
import akuma.whiplash.domains.alarm.persistence.entity.AlarmRingingLogEntity;
import akuma.whiplash.domains.device.persistence.entity.DeviceEntity;
import akuma.whiplash.domains.member.persistence.entity.MemberEntity;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public class AlarmMapper {

    private AlarmMapper() {
        throw new IllegalArgumentException();
    }

    public static AlarmEntity mapToAlarmEntity(
        AlarmRegisterRequest request,
        MemberEntity memberEntity,
        LocalDateTime locationCachedAt
    ) {
        return mapToAlarmEntity(request, memberEntity, null, locationCachedAt);
    }

    public static AlarmEntity mapToAlarmEntity(
        AlarmRegisterRequest request,
        MemberEntity memberEntity,
        DeviceEntity device,
        LocalDateTime locationCachedAt
    ) {
        return alarmBuilder(request, locationCachedAt).member(memberEntity).device(device).build();
    }

    public static AlarmEntity mapToInstallationAlarmEntity(
        AlarmRegisterRequest request, DeviceEntity device, UUID clientAlarmId, LocalDateTime locationCachedAt
    ) {
        return alarmBuilder(request, locationCachedAt).device(device).clientAlarmId(clientAlarmId).build();
    }

    private static AlarmEntity.AlarmEntityBuilder<?, ?> alarmBuilder(
        AlarmRegisterRequest request, LocalDateTime locationCachedAt
    ) {
        boolean googlePlace = request.place().googlePlaceId() != null;
        return AlarmEntity.builder()
            .alarmPurpose(request.alarmPurpose())
            .time(request.alarmTime())
            .repeatDays(mapToWeekdays(request.repeatDays()))
            .soundType(SoundType.from(request.soundType()))
            .latitude(request.place().latitude())
            .longitude(request.place().longitude())
            .address(request.place().address())
            .locationSource(googlePlace ? LocationSource.GOOGLE_PLACE : LocationSource.USER_PIN)
            .googlePlaceId(googlePlace ? request.place().googlePlaceId() : null)
            .locationCachedAt(googlePlace || request.place().address() != null ? locationCachedAt : null)
            .status(AlarmStatus.ACTIVE);
    }

    public static AlarmOccurrenceEntity mapToFirstAlarmOccurrenceEntity(AlarmEntity alarm, LocalDate nextDate, LocalTime alarmTime) {
        return mapToFirstAlarmOccurrenceEntity(alarm, nextDate, alarmTime, LocalDateTime.of(nextDate, alarmTime));
    }

    public static AlarmOccurrenceEntity mapToFirstAlarmOccurrenceEntity(
        AlarmEntity alarm,
        LocalDate nextDate,
        LocalTime alarmTime,
        LocalDateTime scheduledAt
    ) {
        return AlarmOccurrenceEntity.builder()
            .alarm(alarm)
            .occurrenceDate(nextDate)
            .occurrenceTime(alarmTime)
            .scheduledAt(scheduledAt)
            .status(OccurrenceStatus.SCHEDULED)
            .alarmRinging(false)
            .ringingCount(0)
            .reminderSent(false)
            .build();
    }

    public static CreateAlarmResponse mapToCreateAlarmResponse(
        AlarmEntity alarm,
        AlarmOccurrenceEntity occurrence,
        ZoneId memberZone
    ) {
        return CreateAlarmResponse.builder()
            .alarmId(alarm.getId())
            .timeZone(memberZone.getId())
            .nextOccurrence(NextOccurrenceResponse.builder()
                .occurrenceId(occurrence.getId())
                .scheduledDate(occurrence.getOccurrenceDate())
                .scheduledTime(occurrence.getOccurrenceTime().format(DateTimeFormatter.ofPattern("HH:mm")))
                .dayOfWeek(Weekday.getDescriptionOfDayOfWeek(occurrence.getOccurrenceDate().getDayOfWeek()))
                .scheduledAtUtc(AlarmScheduleCalculator.toInstant(
                    occurrence.getOccurrenceDate(),
                    occurrence.getOccurrenceTime(),
                    memberZone
                ).toString())
                .build())
            .build();
    }

    public static AlarmOccurrenceEntity mapToAlarmOccurrenceForDate(AlarmEntity alarm, LocalDate date) {
        return mapToAlarmOccurrenceForDate(alarm, alarm.getTime(), date);
    }

    public static AlarmOccurrenceEntity mapToAlarmOccurrenceForDate(AlarmEntity alarm, LocalTime alarmTime, LocalDate date) {
        return mapToAlarmOccurrenceForDate(alarm, alarmTime, date, LocalDateTime.of(date, alarmTime));
    }

    public static AlarmOccurrenceEntity mapToAlarmOccurrenceForDate(
        AlarmEntity alarm,
        LocalTime alarmTime,
        LocalDate date,
        LocalDateTime scheduledAt
    ) {
        return AlarmOccurrenceEntity.builder()
            .alarm(alarm)
            .occurrenceDate(date)
            .occurrenceTime(alarmTime)
            .scheduledAt(scheduledAt)
            .status(OccurrenceStatus.SCHEDULED)
            .deactivatedAt(null)
            .checkinTime(null)
            .alarmRinging(false)
            .ringingCount(0)
            .reminderSent(false)
            .build();
    }

    public static AlarmRingingLogEntity mapToAlarmRingingLogEntity(
        AlarmOccurrenceEntity occurrence,
        int ringIndex,
        LocalDateTime ringedAt
    ) {
        return AlarmRingingLogEntity.builder()
            .alarmOccurrence(occurrence)
            .ringIndex(ringIndex)
            .ringedAt(ringedAt)
            .build();
    }

    public static AlarmDeactivationLogEntity mapToAlarmDeactivationLogEntity(
        AlarmOccurrenceEntity occurrence,
        MemberEntity member,
        String deviceId,
        LocalDateTime requestedAt,
        LocalDateTime processedAt
    ) {
        return AlarmDeactivationLogEntity.builder()
            .alarmOccurrence(occurrence)
            .member(member)
            .paymentId(null)
            .adProofToken(null)
            .deactivateType(DeactivateType.CHECKIN)
            .requestDeviceId(deviceId)
            .requestedAt(requestedAt)
            .processedAt(processedAt)
            .result(DeactivationResult.SUCCESS)
            .failReason("")
            .build();
    }

    public static AlarmCheckinResponse mapToAlarmCheckinResponse(
        AlarmEntity alarm,
        AlarmOccurrenceEntity nextOccurrence
    ) {
        return AlarmCheckinResponse.builder()
            .alarmId(alarm.getId())
            .nextOccurrence(nextOccurrence == null ? null : AlarmCheckinResponse.NextOccurrenceInfo.builder()
                .occurrenceId(nextOccurrence.getId())
                .scheduledAt(nextOccurrence.getScheduledAt())
                .build())
            .build();
    }

    public static AlarmDeactivationResponse mapToAlarmDeactivationResponse(
        AlarmEntity alarm,
        LocalDateTime deactivatedAt,
        AlarmOccurrenceEntity nextOccurrence
    ) {
        return AlarmDeactivationResponse.builder()
            .alarmId(alarm.getId())
            .deactivatedAt(deactivatedAt)
            .nextOccurrence(nextOccurrence == null ? null : AlarmDeactivationResponse.NextOccurrenceInfo.builder()
                .occurrenceId(nextOccurrence.getId())
                .scheduledAt(nextOccurrence.getScheduledAt())
                .build())
            .build();
    }

    public static AlarmDeactivationLogEntity mapToAdDeactivationLogEntity(
        AlarmOccurrenceEntity occurrence,
        MemberEntity member,
        String adSessionId,
        String deviceId,
        LocalDateTime requestedAt,
        LocalDateTime processedAt
    ) {
        return AlarmDeactivationLogEntity.builder()
            .alarmOccurrence(occurrence)
            .member(member)
            .paymentId(null)
            .adProofToken(adSessionId)
            .deactivateType(DeactivateType.AD)
            .requestDeviceId(deviceId)
            .requestedAt(requestedAt)
            .processedAt(processedAt)
            .result(DeactivationResult.SUCCESS)
            .failReason("")
            .build();
    }

    public static AlarmDeleteLogEntity mapToAdDeleteLogEntity(
        AlarmEntity alarm,
        MemberEntity member,
        String deviceId,
        String adSessionId,
        LocalDateTime requestedAt,
        LocalDateTime deletedAt
    ) {
        return AlarmDeleteLogEntity.builder()
            .alarm(alarm)
            .member(member)
            .requestDeviceId(deviceId)
            .deleteType(DeleteType.AD)
            .reason("")
            .adProofToken(adSessionId)
            .requestedAt(requestedAt)
            .deletedAt(deletedAt)
            .build();
    }

    public static AlarmAdSessionCreateResponse mapToAlarmAdSessionCreateResponse(AdSessionEntity adSession) {
        return AlarmAdSessionCreateResponse.builder()
            .adSessionId(adSession.getAdSessionId())
            .expiresAt(adSession.getExpiresAt())
            .build();
    }

    public static AlarmPreviewDto mapToAlarmPreviewDto(
        AlarmEntity alarm,
        String address,
        LocalDateTime now,
        AlarmOccurrenceEntity latestProcessedOccurrence,
        LocalDate firstDate,
        LocalDate secondDate,
        LocalDate thirdDate,
        Map<LocalDate, Long> occurrenceIdsByDate,
        ZoneId memberZone
    ) {
        boolean isCurrentOccurrenceProcessed = latestProcessedOccurrence != null
            && latestProcessedOccurrence.getOccurrenceDate().isEqual(firstDate);

        String status = mapToStatusLabel(alarm.getStatus());

        boolean unscheduledPastDate = alarm.getClientAlarmId() != null
            && !occurrenceIdsByDate.containsKey(firstDate)
            && !LocalDateTime.of(firstDate, alarm.getTime()).isAfter(now);
        boolean skipFirstDate = isCurrentOccurrenceProcessed || unscheduledPastDate;
        LocalDate resolvedNext = skipFirstDate ? secondDate : firstDate;
        LocalDate resolvedNextNext = skipFirstDate ? thirdDate : secondDate;

        boolean arrivalCheckEnabled = false;
        if (alarm.getStatus() != AlarmStatus.INACTIVE) {
            LocalDateTime alarmDateTime = LocalDateTime.of(resolvedNext, alarm.getTime());
            arrivalCheckEnabled = !now.isBefore(alarmDateTime.minusHours(3));
        }

        return AlarmPreviewDto.builder()
            .alarmId(alarm.getId())
            .clientAlarmId(alarm.getClientAlarmId())
            .alarmPurpose(alarm.getAlarmPurpose())
            .alarmTime(alarm.getTime().format(DateTimeFormatter.ofPattern("HH:mm")))
            .repeatDays(alarm.getRepeatDays().stream().map(Weekday::getDescription).toList())
            .soundType(alarm.getSoundType().name())
            .address(address)
            .status(status)
            .arrivalCheckEnabled(arrivalCheckEnabled)
            .nextOccurrence(mapToOccurrenceInfo(alarm, resolvedNext, occurrenceIdsByDate, memberZone))
            .nextNextOccurrence(mapToOccurrenceInfo(alarm, resolvedNextNext, occurrenceIdsByDate, memberZone))
            .build();
    }

    private static AlarmPreviewDto.OccurrenceInfo mapToOccurrenceInfo(
        AlarmEntity alarm,
        LocalDate occurrenceDate,
        Map<LocalDate, Long> occurrenceIdsByDate,
        ZoneId memberZone
    ) {
        return AlarmPreviewDto.OccurrenceInfo.builder()
            .occurrenceId(occurrenceIdsByDate.get(occurrenceDate))
            .scheduledDate(occurrenceDate)
            .scheduledTime(alarm.getTime().format(DateTimeFormatter.ofPattern("HH:mm")))
            .dayOfWeek(Weekday.getDescriptionOfDayOfWeek(occurrenceDate.getDayOfWeek()))
            .scheduledAtUtc(AlarmScheduleCalculator.toInstant(
                occurrenceDate,
                alarm.getTime(),
                memberZone
            ).toString())
            .build();
    }

    public static AlarmSyncItemDto mapToSyncItem(
        AlarmEntity alarm,
        AlarmOccurrenceEntity nextOccurrence,
        ZoneId memberZone
    ) {
        return AlarmSyncItemDto.builder()
            .alarmId(alarm.getId())
            .clientAlarmId(alarm.getClientAlarmId())
            .status(mapToStatusLabel(alarm.getStatus()))
            .nextOccurrence(nextOccurrence == null ? null : AlarmSyncItemDto.NextOccurrenceInfo.builder()
                .occurrenceId(nextOccurrence.getId())
                .scheduledDate(nextOccurrence.getOccurrenceDate())
                .scheduledTime(nextOccurrence.getOccurrenceTime().format(DateTimeFormatter.ofPattern("HH:mm")))
                .dayOfWeek(Weekday.getDescriptionOfDayOfWeek(nextOccurrence.getOccurrenceDate().getDayOfWeek()))
                .scheduledAtUtc(AlarmScheduleCalculator.toInstant(
                    nextOccurrence.getOccurrenceDate(),
                    nextOccurrence.getOccurrenceTime(),
                    memberZone
                ).toString())
                .build())
            .build();
    }

    public static AlarmSyncResponse mapToSyncResponse(
        LocalDateTime serverTime,
        String timeZone,
        List<AlarmSyncItemDto> alarms
    ) {
        return AlarmSyncResponse.builder()
            .serverTime(serverTime)
            .timeZone(timeZone)
            .alarms(alarms)
            .build();
    }

    private static String mapToStatusLabel(AlarmStatus status) {
        return status == AlarmStatus.INACTIVE ? "비활성화" : "활성화";
    }

    private static List<Weekday> mapToWeekdays(List<String> repeatDays) {
        if (repeatDays == null) return List.of();

        return repeatDays.stream()
            .map(Weekday::from)
            .filter(Objects::nonNull)
            .toList();
    }

    private static String truncateReason(String reason) {
        if (reason == null) return "";
        int maxLength = 2000;
        return reason.length() <= maxLength ? reason : reason.substring(0, maxLength);
    }
}
