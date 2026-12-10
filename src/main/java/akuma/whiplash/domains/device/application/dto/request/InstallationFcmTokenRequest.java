package akuma.whiplash.domains.device.application.dto.request;

import jakarta.validation.constraints.NotBlank;

public record InstallationFcmTokenRequest(
    @NotBlank(message = "FCM 토큰을 입력해주세요.")
    String fcmToken
) {}
