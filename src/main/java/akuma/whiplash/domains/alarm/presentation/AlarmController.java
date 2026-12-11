package akuma.whiplash.domains.alarm.presentation;

import static akuma.whiplash.domains.ad.exception.AdErrorCode.*;
import static akuma.whiplash.domains.alarm.exception.AlarmErrorCode.*;
import static akuma.whiplash.domains.auth.exception.AuthErrorCode.PERMISSION_DENIED;
import static akuma.whiplash.domains.device.exception.DeviceErrorCode.DEVICE_NOT_FOUND;
import static akuma.whiplash.domains.member.exception.MemberErrorCode.MEMBER_NOT_FOUND;
import static akuma.whiplash.global.response.code.CommonErrorCode.METHOD_ARGUMENT_NOT_VALID;

import akuma.whiplash.domains.alarm.application.dto.request.AlarmAdActionRequest;
import akuma.whiplash.domains.alarm.application.dto.request.AlarmCheckinRequest;
import akuma.whiplash.domains.alarm.application.dto.request.AlarmOffAdSessionCreateRequest;
import akuma.whiplash.domains.alarm.application.dto.request.AlarmRegisterRequest;
import akuma.whiplash.domains.alarm.application.dto.response.AlarmAdSessionCreateResponse;
import akuma.whiplash.domains.alarm.application.dto.response.AlarmCheckinResponse;
import akuma.whiplash.domains.alarm.application.dto.response.AlarmDeactivationResponse;
import akuma.whiplash.domains.alarm.application.dto.response.AlarmSyncResponse;
import akuma.whiplash.domains.alarm.application.dto.response.CreateAlarmResponse;
import akuma.whiplash.domains.alarm.application.dto.response.GetAlarmsResponse;
import akuma.whiplash.domains.alarm.application.dto.response.LocationPreparationResponse;
import akuma.whiplash.domains.alarm.application.usecase.AlarmUseCase;
import akuma.whiplash.global.annotation.swagger.CustomErrorCodes;
import akuma.whiplash.global.exception.ApplicationException;
import akuma.whiplash.global.response.ApplicationResponse;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.time.ZoneId;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/alarms")
public class AlarmController {

    private final AlarmUseCase alarmUseCase;

    @CustomErrorCodes(commonErrorCodes = METHOD_ARGUMENT_NOT_VALID, memberErrorCodes = {MEMBER_NOT_FOUND}, deviceErrorCodes = {DEVICE_NOT_FOUND})
    @Operation(summary = "알람 등록", description = "회원 또는 게스트가 현재 인증 주체에 연결된 알람을 등록합니다. 게스트는 Idempotency-Key와 X-Time-Zone을 전달해야 합니다.")
    @PostMapping
    public ApplicationResponse<CreateAlarmResponse> createAlarm(
        @AuthenticationPrincipal Object principal,
        @RequestHeader(value = "Idempotency-Key", required = false)
        @Pattern(regexp = "(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}", message = "METHOD_ARGUMENT_NOT_VALID") String key,
        @RequestHeader(value = "X-Time-Zone", required = false) String timeZone,
        @RequestBody @Valid AlarmRegisterRequest request
    ) {
        AlarmAccessContext context = AlarmAccessContext.from(principal);
        if (context.isGuest()) {
            return ApplicationResponse.onSuccess(alarmUseCase.createInstallationAlarm(
                request, context.installationId(), parseIdempotencyKey(key), parseTimeZone(timeZone)));
        }
        return ApplicationResponse.onSuccess(alarmUseCase.createAlarm(request, context.memberId(), context.deviceId()));
    }

    @CustomErrorCodes(alarmErrorCodes = {ALARM_NOT_FOUND, ALARM_OCCURRENCE_NOT_FOUND, ALREADY_DEACTIVATED, CHECKIN_NOT_YET_AVAILABLE}, authErrorCodes = {PERMISSION_DENIED})
    @Operation(summary = "광고 알람 끄기 세션 발급", description = "AdMob 보상형 광고 표시 전에 발생 건에 귀속된 세션 ID를 발급합니다.")
    @PostMapping("/{alarmId}/off/ad-session")
    public ApplicationResponse<AlarmAdSessionCreateResponse> createOffAdSession(
        @AuthenticationPrincipal Object principal, @PathVariable Long alarmId,
        @RequestBody @Valid AlarmOffAdSessionCreateRequest request
    ) {
        AlarmAccessContext context = AlarmAccessContext.from(principal);
        return ApplicationResponse.onSuccess(context.isGuest()
            ? alarmUseCase.createInstallationOffAdSession(context.installationId(), alarmId, request)
            : alarmUseCase.createOffAdSession(context.memberId(), context.deviceId(), alarmId, request));
    }

    @CustomErrorCodes(alarmErrorCodes = {ALARM_NOT_FOUND, ALARM_OCCURRENCE_NOT_FOUND, ALREADY_DEACTIVATED, CHECKIN_NOT_YET_AVAILABLE}, adErrorCodes = {AD_SESSION_NOT_VERIFIED, AD_SESSION_EXPIRED, AD_SESSION_MISMATCH, AD_SESSION_NOT_FOUND, AD_SESSION_ALREADY_CONSUMED}, authErrorCodes = {PERMISSION_DENIED})
    @Operation(summary = "광고 시청으로 알람 끄기", description = "SSV 검증이 완료된 광고 세션으로 발급 때 지정한 발생 건을 비활성화합니다.")
    @PostMapping("/{alarmId}/off/ad")
    public ApplicationResponse<AlarmDeactivationResponse> deactivateByAd(
        @AuthenticationPrincipal Object principal, @PathVariable Long alarmId,
        @RequestBody @Valid AlarmAdActionRequest request
    ) {
        AlarmAccessContext context = AlarmAccessContext.from(principal);
        return ApplicationResponse.onSuccess(context.isGuest()
            ? alarmUseCase.deactivateInstallationByAd(context.installationId(), alarmId, request)
            : alarmUseCase.deactivateByAd(context.memberId(), context.deviceId(), alarmId, request));
    }

    @CustomErrorCodes(alarmErrorCodes = {ALARM_NOT_FOUND}, authErrorCodes = {PERMISSION_DENIED})
    @Operation(summary = "광고 알람 삭제 세션 발급", description = "AdMob 보상형 광고 표시 전에 삭제용 세션 ID를 발급합니다.")
    @PostMapping("/{alarmId}/delete/ad-session")
    public ApplicationResponse<AlarmAdSessionCreateResponse> createDeleteAdSession(
        @AuthenticationPrincipal Object principal, @PathVariable Long alarmId
    ) {
        AlarmAccessContext context = AlarmAccessContext.from(principal);
        return ApplicationResponse.onSuccess(context.isGuest()
            ? alarmUseCase.createInstallationDeleteAdSession(context.installationId(), alarmId)
            : alarmUseCase.createDeleteAdSession(context.memberId(), context.deviceId(), alarmId));
    }

    @CustomErrorCodes(alarmErrorCodes = {ALARM_NOT_FOUND}, adErrorCodes = {AD_SESSION_NOT_VERIFIED, AD_SESSION_EXPIRED, AD_SESSION_MISMATCH, AD_SESSION_NOT_FOUND, AD_SESSION_ALREADY_CONSUMED}, authErrorCodes = {PERMISSION_DENIED})
    @Operation(summary = "광고 시청으로 알람 삭제", description = "SSV 검증이 완료된 광고 세션으로 알람을 삭제합니다.")
    @PostMapping("/{alarmId}/delete/ad")
    public ApplicationResponse<Void> removeAlarmByAd(
        @AuthenticationPrincipal Object principal, @PathVariable Long alarmId,
        @RequestBody @Valid AlarmAdActionRequest request
    ) {
        AlarmAccessContext context = AlarmAccessContext.from(principal);
        if (context.isGuest()) {
            alarmUseCase.removeInstallationAlarmByAd(context.installationId(), alarmId, request);
        } else {
            alarmUseCase.removeAlarmByAd(context.memberId(), context.deviceId(), alarmId, request);
        }
        return ApplicationResponse.onSuccess();
    }

    @CustomErrorCodes(commonErrorCodes = METHOD_ARGUMENT_NOT_VALID, memberErrorCodes = {MEMBER_NOT_FOUND})
    @Operation(summary = "알람 목록 조회", description = "현재 인증 주체에 연결된 알람 목록을 조회합니다. 게스트는 X-Time-Zone을 전달해야 합니다.")
    @GetMapping
    public ApplicationResponse<GetAlarmsResponse> getAlarms(
        @AuthenticationPrincipal Object principal,
        @RequestHeader(value = "X-Time-Zone", required = false) String timeZone
    ) {
        AlarmAccessContext context = AlarmAccessContext.from(principal);
        return ApplicationResponse.onSuccess(context.isGuest()
            ? alarmUseCase.getInstallationAlarms(context.installationId(), parseTimeZone(timeZone))
            : alarmUseCase.getAlarms(context.memberId(), context.deviceId()));
    }

    @CustomErrorCodes(commonErrorCodes = METHOD_ARGUMENT_NOT_VALID, memberErrorCodes = {MEMBER_NOT_FOUND})
    @Operation(summary = "알람 전체 동기화 조회", description = "서버 기준 알람 상태를 조회하여 로컬 알람과 동기화합니다. 게스트는 X-Time-Zone을 전달해야 합니다.")
    @GetMapping("/sync")
    public ApplicationResponse<AlarmSyncResponse> syncAlarms(
        @AuthenticationPrincipal Object principal,
        @RequestHeader(value = "X-Time-Zone", required = false) String timeZone
    ) {
        AlarmAccessContext context = AlarmAccessContext.from(principal);
        return ApplicationResponse.onSuccess(context.isGuest()
            ? alarmUseCase.getInstallationSyncAlarms(context.installationId(), parseTimeZone(timeZone))
            : alarmUseCase.getSyncAlarms(context.memberId(), context.deviceId()));
    }

    @CustomErrorCodes(alarmErrorCodes = {ALARM_NOT_FOUND, ALARM_OCCURRENCE_NOT_FOUND, ALREADY_DEACTIVATED, CHECKIN_NOT_YET_AVAILABLE}, authErrorCodes = {PERMISSION_DENIED})
    @Operation(summary = "알람 목적지 조회", description = "인증 화면에 표시할 알람 목적지 정보를 반환합니다.")
    @PostMapping("/{alarmId}/occurrences/{occurrenceId}/destination")
    public ApplicationResponse<LocationPreparationResponse> getLocationPreparation(
        @AuthenticationPrincipal Object principal, @PathVariable @Positive Long alarmId,
        @PathVariable @Positive Long occurrenceId
    ) {
        AlarmAccessContext context = AlarmAccessContext.from(principal);
        return ApplicationResponse.onSuccess(context.isGuest()
            ? alarmUseCase.getInstallationLocationPreparation(context.installationId(), alarmId, occurrenceId)
            : alarmUseCase.getLocationPreparation(context.memberId(), alarmId, occurrenceId));
    }

    @CustomErrorCodes(alarmErrorCodes = {ALARM_NOT_FOUND, ALARM_OCCURRENCE_NOT_FOUND, CHECKIN_OUT_OF_RANGE, ALREADY_DEACTIVATED, CHECKIN_NOT_YET_AVAILABLE, ALARM_LOCATION_NOT_READY}, authErrorCodes = {PERMISSION_DENIED})
    @Operation(summary = "알람 도착 인증", description = "알람 도착 인증을 합니다.")
    @PostMapping("/{alarmId}/off/checkin")
    public ApplicationResponse<AlarmCheckinResponse> checkin(
        @PathVariable Long alarmId, @RequestBody @Valid AlarmCheckinRequest request,
        @AuthenticationPrincipal Object principal
    ) {
        AlarmAccessContext context = AlarmAccessContext.from(principal);
        return ApplicationResponse.onSuccess(context.isGuest()
            ? alarmUseCase.checkinInstallationAlarm(context.installationId(), alarmId, request)
            : alarmUseCase.checkinAlarm(context.memberId(), alarmId, request));
    }

    @CustomErrorCodes(alarmErrorCodes = {ALARM_NOT_FOUND, ALARM_OCCURRENCE_NOT_FOUND, ALREADY_DEACTIVATED, NOT_ALARM_TIME}, authErrorCodes = {PERMISSION_DENIED})
    @Operation(summary = "알람 울림", description = "알람이 울릴 때 호출합니다.")
    @PostMapping("/{alarmId}/ring")
    public ApplicationResponse<Void> ringAlarm(@AuthenticationPrincipal Object principal, @PathVariable Long alarmId) {
        AlarmAccessContext context = AlarmAccessContext.from(principal);
        if (context.isGuest()) {
            alarmUseCase.ringInstallationAlarm(context.installationId(), alarmId);
        } else {
            alarmUseCase.ringAlarm(context.memberId(), alarmId, context.deviceId());
        }
        return ApplicationResponse.onSuccess();
    }

    private static UUID parseIdempotencyKey(String key) {
        if (key == null) {
            throw ApplicationException.from(METHOD_ARGUMENT_NOT_VALID);
        }
        try {
            return UUID.fromString(key);
        } catch (IllegalArgumentException ignored) {
            throw ApplicationException.from(METHOD_ARGUMENT_NOT_VALID);
        }
    }

    private static ZoneId parseTimeZone(String timeZone) {
        if (timeZone == null || timeZone.isBlank()) {
            throw ApplicationException.from(METHOD_ARGUMENT_NOT_VALID);
        }
        try {
            ZoneId zone = ZoneId.of(timeZone);
            if (!ZoneId.getAvailableZoneIds().contains(timeZone)) {
                throw ApplicationException.from(METHOD_ARGUMENT_NOT_VALID);
            }
            return zone;
        } catch (java.time.DateTimeException ignored) {
            throw ApplicationException.from(METHOD_ARGUMENT_NOT_VALID);
        }
    }
}
