package akuma.whiplash.domains.alarm.presentation;

import static akuma.whiplash.domains.alarm.exception.AlarmErrorCode.*;
import static akuma.whiplash.domains.auth.exception.AuthErrorCode.*;
import static akuma.whiplash.global.response.code.CommonErrorCode.METHOD_ARGUMENT_NOT_VALID;

import akuma.whiplash.domains.alarm.application.dto.request.AlarmRegisterRequest;
import akuma.whiplash.domains.alarm.application.dto.response.AlarmSyncResponse;
import akuma.whiplash.domains.alarm.application.dto.response.CreateAlarmResponse;
import akuma.whiplash.domains.alarm.application.dto.response.GetAlarmsResponse;
import akuma.whiplash.domains.alarm.application.usecase.AlarmUseCase;
import akuma.whiplash.global.annotation.swagger.CustomErrorCodes;
import akuma.whiplash.global.config.security.jwt.InstallationPrincipal;
import akuma.whiplash.global.response.ApplicationResponse;
import akuma.whiplash.global.validation.annotation.IanaTimeZoneFormat;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.time.ZoneId;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/installations/alarms")
public class InstallationAlarmController {

    private final AlarmUseCase alarmUseCase;

    @PostMapping
    @Operation(summary = "설치 알람 등록", description = "앱이 알람 생성 시 보관한 UUID를 Idempotency-Key로 재사용하면 기존 알람을 반환합니다.")
    @CustomErrorCodes(commonErrorCodes = METHOD_ARGUMENT_NOT_VALID, authErrorCodes = {INVALID_TOKEN, TOKEN_EXPIRED, PERMISSION_DENIED},
        alarmErrorCodes = {INVALID_WEEKDAY, ALARM_NOT_FOUND, ALARM_OCCURRENCE_NOT_FOUND})
    public ApplicationResponse<CreateAlarmResponse> createAlarm(
        @AuthenticationPrincipal InstallationPrincipal installation,
        @RequestHeader("Idempotency-Key")
        @Pattern(regexp = "(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}", message = "METHOD_ARGUMENT_NOT_VALID") String key,
        @RequestHeader("X-Time-Zone") @IanaTimeZoneFormat(message = "METHOD_ARGUMENT_NOT_VALID") String timeZone,
        @Valid @RequestBody AlarmRegisterRequest request
    ) {
        return ApplicationResponse.onSuccess(alarmUseCase.createInstallationAlarm(
            request, installation.deviceId(), UUID.fromString(key), ZoneId.of(timeZone)));
    }

    @GetMapping
    @Operation(summary = "설치 알람 목록 조회")
    @CustomErrorCodes(commonErrorCodes = METHOD_ARGUMENT_NOT_VALID, authErrorCodes = {INVALID_TOKEN, TOKEN_EXPIRED, PERMISSION_DENIED})
    public ApplicationResponse<GetAlarmsResponse> getAlarms(
        @AuthenticationPrincipal InstallationPrincipal installation,
        @RequestHeader("X-Time-Zone") @IanaTimeZoneFormat(message = "METHOD_ARGUMENT_NOT_VALID") String timeZone
    ) {
        return ApplicationResponse.onSuccess(alarmUseCase.getInstallationAlarms(installation.deviceId(), ZoneId.of(timeZone)));
    }

    @GetMapping("/sync")
    @Operation(summary = "설치 알람 동기화")
    @CustomErrorCodes(commonErrorCodes = METHOD_ARGUMENT_NOT_VALID, authErrorCodes = {INVALID_TOKEN, TOKEN_EXPIRED, PERMISSION_DENIED})
    public ApplicationResponse<AlarmSyncResponse> getSyncAlarms(
        @AuthenticationPrincipal InstallationPrincipal installation,
        @RequestHeader("X-Time-Zone") @IanaTimeZoneFormat(message = "METHOD_ARGUMENT_NOT_VALID") String timeZone
    ) {
        return ApplicationResponse.onSuccess(alarmUseCase.getInstallationSyncAlarms(installation.deviceId(), ZoneId.of(timeZone)));
    }
}
