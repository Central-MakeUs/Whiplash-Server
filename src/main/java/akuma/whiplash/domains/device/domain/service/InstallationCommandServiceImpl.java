package akuma.whiplash.domains.device.domain.service;

import static akuma.whiplash.domains.auth.exception.AuthErrorCode.INVALID_TOKEN;

import akuma.whiplash.domains.device.exception.DeviceErrorCode;
import akuma.whiplash.domains.device.persistence.entity.DeviceEntity;
import akuma.whiplash.domains.device.persistence.repository.DeviceRepository;
import akuma.whiplash.global.exception.ApplicationException;
import akuma.whiplash.global.log.NoMethodLog;
import akuma.whiplash.global.util.date.TimeProvider;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import akuma.whiplash.infrastructure.redis.RedisService;

@Service
@NoMethodLog
@Transactional
@RequiredArgsConstructor
public class InstallationCommandServiceImpl implements InstallationCommandService {

    private final DeviceRepository devices;
    private final TimeProvider timeProvider;
    private final RedisService redisService;

    @Override
    public DeviceEntity getVerifiedDevice(UUID deviceId, String installationSecret) {
        byte[] hash = hashSecret(installationSecret);
        devices.insertIfAbsent(deviceId.toString(), hash, timeProvider.now());
        return devices.findByDeviceIdForUpdate(deviceId)
            .filter(device -> device.matchesSecretHash(hash))
            .orElseThrow(() -> ApplicationException.from(INVALID_TOKEN));
    }

    @Override
    public void registerFcmToken(UUID deviceId, String fcmToken) {
        if (devices.findByDeviceId(deviceId).isEmpty()) {
            throw ApplicationException.from(DeviceErrorCode.DEVICE_NOT_FOUND);
        }
        redisService.upsertInstallationFcmToken(deviceId.toString(), fcmToken);
    }

    private static byte[] hashSecret(String secret) {
        if (secret == null || secret.length() != 43) {
            throw ApplicationException.from(INVALID_TOKEN);
        }
        try {
            byte[] bytes = Base64.getUrlDecoder().decode(secret);
            if (bytes.length != 32 || !Base64.getUrlEncoder().withoutPadding().encodeToString(bytes).equals(secret)) {
                throw ApplicationException.from(INVALID_TOKEN);
            }
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (IllegalArgumentException e) {
            throw ApplicationException.from(INVALID_TOKEN);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
