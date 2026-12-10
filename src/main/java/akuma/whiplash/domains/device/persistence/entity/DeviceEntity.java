package akuma.whiplash.domains.device.persistence.entity;

import akuma.whiplash.global.entity.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.security.MessageDigest;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Getter
@SuperBuilder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "device", uniqueConstraints = @UniqueConstraint(name = "uk_device_uuid", columnNames = "device_id"))
public class DeviceEntity extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "device_id", nullable = false, updatable = false, length = 16)
    private UUID deviceId;

    @Getter(AccessLevel.NONE)
    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "installation_secret_hash", updatable = false, length = 32)
    private byte[] installationSecretHash;

    @Column(name = "time_zone", length = 64)
    private String timeZone;

    public void updateTimeZone(String timeZone) {
        this.timeZone = timeZone;
    }

    public boolean matchesSecretHash(byte[] candidateHash) {
        return installationSecretHash != null && MessageDigest.isEqual(installationSecretHash, candidateHash);
    }
}
