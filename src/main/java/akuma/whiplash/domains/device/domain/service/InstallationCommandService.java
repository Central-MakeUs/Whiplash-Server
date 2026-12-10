package akuma.whiplash.domains.device.domain.service;

import akuma.whiplash.domains.device.persistence.entity.DeviceEntity;
import java.util.UUID;

public interface InstallationCommandService {

    DeviceEntity getVerifiedDevice(UUID deviceId, String installationSecret);

    void registerFcmToken(UUID deviceId, String fcmToken);
}
