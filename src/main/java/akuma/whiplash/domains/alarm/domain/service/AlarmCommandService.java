package akuma.whiplash.domains.alarm.domain.service;

import akuma.whiplash.domains.alarm.application.dto.request.AlarmAdActionRequest;
import akuma.whiplash.domains.alarm.application.dto.request.AlarmOffAdSessionCreateRequest;
import akuma.whiplash.domains.alarm.application.dto.request.AlarmCheckinRequest;
import akuma.whiplash.domains.alarm.application.dto.request.AlarmRegisterRequest;
import akuma.whiplash.domains.alarm.application.dto.response.AlarmAdSessionCreateResponse;
import akuma.whiplash.domains.alarm.application.dto.response.AlarmCheckinResponse;
import akuma.whiplash.domains.alarm.application.dto.response.AlarmDeactivationResponse;
import akuma.whiplash.domains.alarm.application.dto.response.CreateAlarmResponse;
import java.time.ZoneId;
import java.util.UUID;
import java.util.Set;

public interface AlarmCommandService {

    CreateAlarmResponse createAlarm(AlarmRegisterRequest request, Long memberId, String deviceId);
    CreateAlarmResponse createInstallationAlarm(AlarmRegisterRequest request, UUID deviceId, UUID clientAlarmId, ZoneId zone);
    AlarmAdSessionCreateResponse createOffAdSession(Long memberId, String deviceId, Long alarmId, AlarmOffAdSessionCreateRequest request);
    AlarmDeactivationResponse deactivateByAd(Long memberId, String deviceId, Long alarmId, AlarmAdActionRequest request);
    AlarmAdSessionCreateResponse createDeleteAdSession(Long memberId, String deviceId, Long alarmId);
    void removeAlarmByAd(Long memberId, String deviceId, Long alarmId, AlarmAdActionRequest request);
    AlarmCheckinResponse checkinAlarm(Long memberId, Long alarmId, AlarmCheckinRequest request);
    AlarmAdSessionCreateResponse createInstallationOffAdSession(UUID deviceId, Long alarmId, AlarmOffAdSessionCreateRequest request);
    AlarmDeactivationResponse deactivateInstallationByAd(UUID deviceId, Long alarmId, AlarmAdActionRequest request);
    AlarmCheckinResponse checkinInstallationAlarm(UUID deviceId, Long alarmId, AlarmCheckinRequest request);
    AlarmAdSessionCreateResponse createInstallationDeleteAdSession(UUID deviceId, Long alarmId);
    void removeInstallationAlarmByAd(UUID deviceId, Long alarmId, AlarmAdActionRequest request);
    void ringAlarm(Long memberId, Long alarmId, String deviceId);
    void ringInstallationAlarm(UUID deviceId, Long alarmId);
    void markReminderSent(Set<Long> occurrenceIds);
}
