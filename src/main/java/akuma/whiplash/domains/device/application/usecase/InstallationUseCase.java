package akuma.whiplash.domains.device.application.usecase;

import akuma.whiplash.domains.device.application.dto.request.InstallationTokenRequest;
import akuma.whiplash.domains.device.application.dto.response.InstallationTokenResponse;
import akuma.whiplash.domains.device.domain.service.InstallationCommandService;
import akuma.whiplash.global.annotation.architecture.UseCase;
import akuma.whiplash.global.config.security.jwt.JwtProvider;
import java.util.UUID;
import lombok.RequiredArgsConstructor;

@UseCase
@RequiredArgsConstructor
public class InstallationUseCase {

    private final InstallationCommandService installationCommandService;
    private final JwtProvider jwtProvider;

    public InstallationTokenResponse createToken(InstallationTokenRequest request) {
        var device = installationCommandService.getVerifiedDevice(
            UUID.fromString(request.deviceId()), request.installationSecret()
        );
        return new InstallationTokenResponse("Bearer " + jwtProvider.createInstallationAccessToken(device.getDeviceId()));
    }

    public void registerFcmToken(UUID deviceId, String fcmToken) {
        installationCommandService.registerFcmToken(deviceId, fcmToken);
    }
}
