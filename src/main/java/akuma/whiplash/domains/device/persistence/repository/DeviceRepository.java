package akuma.whiplash.domains.device.persistence.repository;

import akuma.whiplash.domains.device.persistence.entity.DeviceEntity;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DeviceRepository extends JpaRepository<DeviceEntity, Long> {

    Optional<DeviceEntity> findByDeviceId(UUID deviceId);

    @Modifying
    @Query(value = """
        INSERT INTO device (device_id, installation_secret_hash, created_at, updated_at)
        VALUES (UUID_TO_BIN(:uuid), :hash, :now, :now)
        ON DUPLICATE KEY UPDATE id = id
        """, nativeQuery = true)
    void insertIfAbsent(@Param("uuid") String deviceId, @Param("hash") byte[] secretHash,
                        @Param("now") LocalDateTime now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from DeviceEntity d where d.deviceId = :uuid")
    Optional<DeviceEntity> findByDeviceIdForUpdate(@Param("uuid") UUID deviceId);
}
