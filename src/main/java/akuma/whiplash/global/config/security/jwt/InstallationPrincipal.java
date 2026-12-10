package akuma.whiplash.global.config.security.jwt;

import java.util.UUID;

public record InstallationPrincipal(UUID deviceId) {

    public static final String AUTHORITY = "INSTALLATION";
}
