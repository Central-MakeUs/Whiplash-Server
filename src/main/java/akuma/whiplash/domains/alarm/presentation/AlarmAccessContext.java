package akuma.whiplash.domains.alarm.presentation;

import akuma.whiplash.domains.auth.application.dto.etc.MemberContext;
import akuma.whiplash.global.config.security.jwt.InstallationPrincipal;
import java.util.UUID;

record AlarmAccessContext(Long memberId, String deviceId, UUID installationId) {

    static AlarmAccessContext from(Object principal) {
        if (principal instanceof MemberContext member) {
            return new AlarmAccessContext(member.memberId(), member.deviceId(), null);
        }
        if (principal instanceof InstallationPrincipal installation) {
            return new AlarmAccessContext(null, installation.deviceId().toString(), installation.deviceId());
        }
        throw new IllegalArgumentException("Unsupported alarm principal");
    }

    boolean isGuest() {
        return installationId != null;
    }
}
