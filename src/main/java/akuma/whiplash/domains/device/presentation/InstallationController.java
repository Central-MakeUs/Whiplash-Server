package akuma.whiplash.domains.device.presentation;

import static akuma.whiplash.domains.auth.exception.AuthErrorCode.INVALID_TOKEN;
import static akuma.whiplash.domains.auth.exception.AuthErrorCode.PERMISSION_DENIED;
import static akuma.whiplash.domains.auth.exception.AuthErrorCode.TOKEN_EXPIRED;
import static akuma.whiplash.global.response.code.CommonErrorCode.BAD_REQUEST;
import static akuma.whiplash.global.response.code.CommonErrorCode.METHOD_ARGUMENT_NOT_VALID;
import static akuma.whiplash.domains.device.exception.DeviceErrorCode.DEVICE_NOT_FOUND;

import akuma.whiplash.domains.device.application.dto.request.InstallationFcmTokenRequest;
import akuma.whiplash.domains.device.application.dto.request.InstallationTokenRequest;
import akuma.whiplash.domains.device.application.dto.response.InstallationTokenResponse;
import akuma.whiplash.domains.device.application.usecase.InstallationUseCase;
import akuma.whiplash.global.annotation.swagger.CustomErrorCodes;
import akuma.whiplash.global.config.security.jwt.InstallationPrincipal;
import akuma.whiplash.global.log.NoMethodLog;
import akuma.whiplash.global.response.ApplicationResponse;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/installations")
public class InstallationController {

    private final InstallationUseCase installationUseCase;

    @NoMethodLog
    @CustomErrorCodes(commonErrorCodes = {BAD_REQUEST, METHOD_ARGUMENT_NOT_VALID}, authErrorCodes = {INVALID_TOKEN})
    @Operation(summary = "설치 토큰 발급", description = "새 설치를 등록하거나 기존 설치의 비밀값을 확인하여 접근 토큰을 발급합니다.")
    @PostMapping("/token")
    public ApplicationResponse<InstallationTokenResponse> createToken(@Valid @RequestBody InstallationTokenRequest request) {
        return ApplicationResponse.onSuccess(installationUseCase.createToken(request));
    }

    @CustomErrorCodes(authErrorCodes = {INVALID_TOKEN, TOKEN_EXPIRED, PERMISSION_DENIED})
    @Operation(summary = "인증된 설치 조회")
    @GetMapping("/me")
    public ApplicationResponse<InstallationPrincipal> getInstallation(@AuthenticationPrincipal InstallationPrincipal installation) {
        return ApplicationResponse.onSuccess(installation);
    }

    @CustomErrorCodes(commonErrorCodes = METHOD_ARGUMENT_NOT_VALID,
        deviceErrorCodes = {DEVICE_NOT_FOUND}, authErrorCodes = {INVALID_TOKEN, TOKEN_EXPIRED, PERMISSION_DENIED})
    @Operation(summary = "설치 FCM 토큰 등록", description = "인증된 설치의 푸시 토큰을 등록하거나 갱신합니다.")
    @PutMapping("/fcm-token")
    public ApplicationResponse<Void> registerFcmToken(
        @AuthenticationPrincipal InstallationPrincipal installation,
        @Valid @RequestBody InstallationFcmTokenRequest request
    ) {
        installationUseCase.registerFcmToken(installation.deviceId(), request.fcmToken());
        return ApplicationResponse.onSuccess();
    }
}
