package akuma.whiplash.domains.device.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import akuma.whiplash.common.config.IntegrationTest;
import akuma.whiplash.domains.auth.exception.AuthErrorCode;
import akuma.whiplash.domains.device.persistence.repository.DeviceRepository;
import akuma.whiplash.domains.member.persistence.repository.MemberRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@IntegrationTest
@AutoConfigureMockMvc
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DisplayName("InstallationController Integration Test")
class InstallationControllerIntegrationTest {

    private static final String BASE = "/api/v1/installations";
    private static final SecureRandom RANDOM = new SecureRandom();

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private DeviceRepository devices;
    @Autowired private MemberRepository members;
    @Value("${jwt.secret-key}") private String jwtSecret;

    private final UUID deviceId = UUID.randomUUID();

    @AfterEach
    void removeTestInstallation() {
        devices.findByDeviceId(deviceId).ifPresent(devices::delete);
    }

    @Nested
    @DisplayName("createToken - 설치 등록 및 재발급")
    class CreateTokenTest {

        @Test
        @DisplayName("성공: 첫 응답을 유실해도 같은 설치로 재진입하고 회원은 생성되지 않는다")
        void success() throws Exception {
            // given
            String secret = newSecret();
            long originalMemberCount = members.count();
            issue(secret).andExpect(status().isOk());
            long originalId = devices.findByDeviceId(deviceId).orElseThrow().getId();

            // when
            String token = readToken(issue(secret), secret);

            // then
            expectOwnInstallation(token);
            assertThat(devices.findByDeviceId(deviceId).orElseThrow().getId()).isEqualTo(originalId);
            assertThat(members.count()).isEqualTo(originalMemberCount);
        }

        @Test
        @DisplayName("실패: UUID만 제출하거나 다른 비밀값을 쓰면 자격을 발급하거나 교체하지 않는다")
        void fail_missingOrWrongSecret() throws Exception {
            // given
            String secret = newSecret();
            issue(secret).andExpect(status().isOk());
            String wrongSecret = newSecret();

            // when & then
            requestToken(Map.of("deviceId", deviceId)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.result.accessToken").doesNotExist());
            String errorBody = issue(wrongSecret).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(AuthErrorCode.INVALID_TOKEN.getCustomCode()))
                .andExpect(jsonPath("$.result.accessToken").doesNotExist())
                .andReturn().getResponse().getContentAsString();
            assertThat(errorBody).doesNotContain(secret, wrongSecret);
            expectOwnInstallation(readToken(issue(secret), secret));
        }

        @Test
        @DisplayName("실패: 규격 밖의 비밀값은 응답에 노출하거나 등록하지 않는다")
        void fail_invalidSecret() throws Exception {
            // given
            String invalidSecret = "invalid-secret-must-not-appear-in-response";

            // when
            String response = issue(invalidSecret).andExpect(status().isBadRequest())
                .andReturn().getResponse().getContentAsString();

            // then
            assertThat(response).doesNotContain(invalidSecret);
            assertThat(devices.findByDeviceId(deviceId)).isEmpty();
        }

        @Test
        @DisplayName("성공: 동시에 같은 자격으로 최초 등록하면 두 요청 모두 하나의 설치에 접근한다")
        void success_concurrentRetries() throws Exception {
            // given
            String secret = newSecret();
            long originalDeviceCount = devices.count();

            // when
            List<ResultActions> responses = registerConcurrently(secret, secret);

            // then
            for (ResultActions response : responses) {
                expectOwnInstallation(readToken(response, secret));
            }
            assertThat(devices.count()).isEqualTo(originalDeviceCount + 1);
        }

        @Test
        @DisplayName("실패: 서로 다른 비밀값으로 동시에 등록하면 최초 자격만 유지된다")
        void fail_competingSecrets() throws Exception {
            // given
            String first = newSecret();
            String second = newSecret();

            // when
            List<ResultActions> responses = registerConcurrently(first, second);

            // then
            List<Integer> statuses = responses.stream()
                .map(response -> response.andReturn().getResponse().getStatus())
                .toList();
            assertThat(statuses).containsExactlyInAnyOrder(200, 401);
            String winningSecret = statuses.get(0) == 200 ? first : second;
            String rejectedSecret = statuses.get(0) == 401 ? first : second;
            expectOwnInstallation(readToken(issue(winningSecret), winningSecret));
            issue(rejectedSecret).andExpect(status().isUnauthorized());
        }
    }

    @Nested
    @DisplayName("getInstallation - 설치 토큰 인증")
    class GetInstallationTest {

        @Test
        @DisplayName("성공: 만료된 JWT는 거부되고 저장한 비밀값으로 새 JWT를 발급받는다")
        void success() throws Exception {
            // given
            String secret = newSecret();
            String token = readToken(issue(secret), secret);
            SecretKey key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(jwtSecret));
            Claims claims = Jwts.parserBuilder().setSigningKey(key).build()
                .parseClaimsJws(token.substring("Bearer ".length())).getBody();
            String expired = Jwts.builder().setClaims(claims)
                .setExpiration(Date.from(Instant.EPOCH))
                .signWith(key, SignatureAlgorithm.HS256).compact();

            // when & then
            mockMvc.perform(get(BASE + "/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + expired))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(AuthErrorCode.TOKEN_EXPIRED.getCustomCode()));
            expectOwnInstallation(readToken(issue(secret), secret));
        }

        @Test
        @DisplayName("실패: 설치 자격으로 회원 전용 및 기본 인가 경로에 접근할 수 없다")
        void fail_memberAuthorization() throws Exception {
            // given
            String secret = newSecret();
            String token = readToken(issue(secret), secret);

            // when & then
            mockMvc.perform(delete("/api/v1/members").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/places/autocomplete").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isForbidden());
            mockMvc.perform(get(BASE + "/me").param("deviceId", deviceId.toString()))
                .andExpect(status().isUnauthorized());
        }
    }

    private List<ResultActions> registerConcurrently(String first, String second) throws Exception {
        ExecutorService workers = Executors.newFixedThreadPool(2);
        CyclicBarrier start = new CyclicBarrier(2);
        try {
            Future<ResultActions> firstResult = workers.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return issue(first);
            });
            Future<ResultActions> secondResult = workers.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return issue(second);
            });
            return List.of(firstResult.get(30, TimeUnit.SECONDS), secondResult.get(30, TimeUnit.SECONDS));
        } finally {
            workers.shutdownNow();
        }
    }

    private ResultActions issue(String secret) throws Exception {
        return requestToken(Map.of("deviceId", deviceId, "installationSecret", secret));
    }

    private ResultActions requestToken(Map<String, ?> body) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/guest-login").contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsBytes(body)));
    }

    private String readToken(ResultActions response, String secret) throws Exception {
        String body = response.andExpect(status().isOk())
            .andExpect(jsonPath("$.result.accessToken", startsWith("Bearer ")))
            .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain(secret);
        return objectMapper.readTree(body).path("result").path("accessToken").textValue();
    }

    private void expectOwnInstallation(String token) throws Exception {
        mockMvc.perform(get(BASE + "/me").header(HttpHeaders.AUTHORIZATION, token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.result.deviceId").value(deviceId.toString()));
    }

    private static String newSecret() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
