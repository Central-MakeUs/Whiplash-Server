package akuma.whiplash.domains.device.application.dto.response;

public record InstallationTokenResponse(String accessToken) {
    @Override
    public String toString() {
        return "InstallationTokenResponse[redacted]";
    }
}
