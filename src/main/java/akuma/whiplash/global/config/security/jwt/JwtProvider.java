package akuma.whiplash.global.config.security.jwt;

import static akuma.whiplash.global.config.security.jwt.constants.TokenType.ACCESS;
import static akuma.whiplash.global.config.security.jwt.constants.TokenType.REFRESH;
import static akuma.whiplash.global.config.security.jwt.constants.TokenType.INSTALLATION_ACCESS;

import akuma.whiplash.domains.member.domain.contants.Role;
import akuma.whiplash.global.util.date.TimeProvider;
import akuma.whiplash.infrastructure.redis.RedisRepository;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.UUID;
import javax.crypto.SecretKey;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class JwtProvider {

    private final RedisRepository redisRepository;

    private final TimeProvider timeProvider;

    @Value("${jwt.secret-key}")
    private String secret;

    @Value("${jwt.refresh-expiration}")
    private int refreshExpiration;

    @Value("${jwt.access-expiration}")
    private int accessExpiration;

    private static final String ROLE = "role";
    private static final String TYPE = "type";
    private static final String DEVICE_ID = "deviceId";


    public String createInstallationAccessToken(UUID deviceId) {
        return Jwts.builder()
            .claim(TYPE, INSTALLATION_ACCESS)
            .setSubject(deviceId.toString())
            .setId(UUID.randomUUID().toString())
            .setExpiration(Date.from(timeProvider.instant().plusSeconds(accessExpiration)))
            .signWith(getSecretKey(), SignatureAlgorithm.HS256)
            .compact();
    }

    public String generateAccessToken(Long memberId, Role role, String deviceId) {
        SecretKey key = getSecretKey();
        Instant accessDate = getExpiration(accessExpiration);

        return Jwts.builder()
            .claim(ROLE, role)
            .claim(TYPE, ACCESS)
            .claim(DEVICE_ID, deviceId)
            .setSubject(memberId.toString())
            .setExpiration(Date.from(accessDate))
            .signWith(key, SignatureAlgorithm.HS256)
            .compact();
    }

    public String generateRefreshToken(Long memberId, String deviceId, Role role) {
        SecretKey key = getSecretKey();
        Instant refreshDate = getExpiration(refreshExpiration);

        String refreshToken = Jwts.builder()
            .claim(ROLE, role)
            .claim(TYPE, REFRESH)
            .claim(DEVICE_ID, deviceId)
            .setSubject(memberId.toString())
            .setExpiration(Date.from(refreshDate))
            .signWith(key, SignatureAlgorithm.HS256)
            .compact();


        String redisKey = REFRESH + ":" + memberId + ":" + deviceId;

        redisRepository.setValues(
            redisKey,
            refreshToken,
            Duration.ofSeconds(refreshExpiration)
        );

        return refreshToken;
    }


    private SecretKey getSecretKey() {
        return Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret));
    }

    private Instant getExpiration(long expiration) {
        return LocalDateTime.now().plusSeconds(expiration).atZone(ZoneId.systemDefault()).toInstant();
    }
}
