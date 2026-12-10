package akuma.whiplash.domains.device.application.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record InstallationTokenRequest(
    @NotNull
    @Pattern(regexp = "(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}",
        message = "하이픈을 포함한 설치 UUID를 입력해 주세요.")
    String deviceId,

    @Schema(description = "설치 시 생성하여 보관한 무작위 32바이트의 패딩 없는 Base64URL 인코딩")
    @NotNull
    // 32 bytes leave two zero padding bits in the final Base64URL character.
    @Pattern(regexp = "[A-Za-z0-9_-]{42}[AEIMQUYcgkosw048]", message = "설치 비밀값 형식이 올바르지 않습니다.")
    String installationSecret
) {
    @Override
    public String toString() {
        return "InstallationTokenRequest[redacted]";
    }
}
