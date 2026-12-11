package akuma.whiplash.domains.alarm.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import akuma.whiplash.common.config.IntegrationTest;
import akuma.whiplash.domains.device.persistence.repository.DeviceRepository;
import akuma.whiplash.common.fixture.MemberFixture;
import akuma.whiplash.domains.alarm.application.dto.request.AlarmRegisterRequest;
import akuma.whiplash.domains.alarm.application.dto.request.PlaceRequest;
import akuma.whiplash.domains.alarm.persistence.repository.AlarmOccurrenceRepository;
import akuma.whiplash.domains.member.persistence.repository.MemberRepository;
import akuma.whiplash.global.config.security.jwt.JwtProvider;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@IntegrationTest
@AutoConfigureMockMvc
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class InstallationAlarmControllerIntegrationTest {

    private static final String BASE = "/api/v1/alarms";
    private static final String SECRET = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private DeviceRepository devices;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private AlarmOccurrenceRepository occurrences;
    @Autowired private MemberRepository members;
    @Autowired private JwtProvider jwtProvider;

    private static final String ZONE = "America/New_York";
    private static final AlarmRegisterRequest ALARM = new AlarmRegisterRequest(
        new PlaceRequest("학교 정문", 37.5665, 126.978, null, null), "등교",
        LocalTime.of(8, 30), List.of("MONDAY"), "KARINA_SCOLDING");
    private final UUID otherDeviceId = UUID.randomUUID();
    private final UUID deviceId = UUID.randomUUID();

    @AfterEach
    void cleanup() {
        for (UUID uuid : List.of(deviceId, otherDeviceId)) {
            devices.findByDeviceId(uuid).ifPresent(device -> {
                jdbc.update("DELETE ao FROM alarm_occurrence ao JOIN alarm a ON ao.alarm_id = a.id WHERE a.device_id = ?", device.getId());
                jdbc.update("DELETE FROM alarm WHERE device_id = ?", device.getId());
                devices.delete(device);
            });
        }
    }

    @Nested
    @DisplayName("getAlarms - 설치별 알람 목록")
    class GetAlarmsTest {
        @Test
        @DisplayName("성공: 새 설치는 빈 목록으로 시작한다")
        void success() throws Exception {
            // given
            String token = issue(deviceId);

            // when
            var response = mockMvc.perform(get(BASE).header(HttpHeaders.AUTHORIZATION, token)
                .header("X-Time-Zone", "Asia/Seoul"));

            // then
            response.andExpect(status().isOk()).andExpect(jsonPath("$.result.alarms").isEmpty());
        }
    }

    @Nested
    @DisplayName("createAlarm - 게스트 알람 등록과 재전송")
    class CreateAlarmTest {
        @Test
        @DisplayName("성공: 동시 등록과 자격 재발급 후 재시도에도 알람과 첫 회차는 한 건이다")
        void success() throws Exception {
            // given
            long memberCount = members.count();
            String token = issue(deviceId);
            UUID key = UUID.randomUUID();
            var start = new CyclicBarrier(2);
            Callable<JsonNode> attempt = () -> {
                start.await(10, TimeUnit.SECONDS);
                return create(token, key);
            };

            // when
            var workers = Executors.newFixedThreadPool(2);
            JsonNode first;
            JsonNode second;
            try {
                var a = workers.submit(attempt);
                var b = workers.submit(attempt);
                first = a.get(30, TimeUnit.SECONDS);
                second = b.get(30, TimeUnit.SECONDS);
            } finally {
                workers.shutdownNow();
            }
            JsonNode replay = create(issue(deviceId), key);

            // then
            assertThat(second).isEqualTo(first);
            assertThat(replay).isEqualTo(first);
            long alarmId = first.required("alarmId").longValue();
            long occurrenceId = first.required("nextOccurrence").required("occurrenceId").longValue();
            assertThat(occurrences.findAllByAlarmId(alarmId)).singleElement()
                .satisfies(occurrence -> assertThat(occurrence.getId()).isEqualTo(occurrenceId));
            assertThat(members.count()).isEqualTo(memberCount);
            for (String path : List.of(BASE, BASE + "/sync")) {
                read(token, path)
                    .andExpect(jsonPath("$.result.timeZone").value(ZONE))
                    .andExpect(jsonPath("$.result.alarms.length()").value(1))
                    .andExpect(jsonPath("$.result.alarms[0].alarmId").value(alarmId))
                    .andExpect(jsonPath("$.result.alarms[0].clientAlarmId").value(key.toString()));
            }
        }

        @Test
        @DisplayName("성공: 같은 이름을 여러 번 쓸 수 있고 같은 요청 키도 설치마다 독립적이다")
        void success_sameNameAcrossInstallations() throws Exception {
            // given
            String ownToken = issue(deviceId);
            String otherToken = issue(otherDeviceId);
            UUID sharedKey = UUID.randomUUID();
            UUID anotherKey = UUID.randomUUID();

            // when
            long first = create(ownToken, sharedKey).required("alarmId").longValue();
            long second = create(ownToken, anotherKey).required("alarmId").longValue();
            long other = create(otherToken, sharedKey).required("alarmId").longValue();

            // then
            assertThat(List.of(first, second, other)).doesNotHaveDuplicates();
            for (String path : List.of(BASE, BASE + "/sync")) {
                read(ownToken, path)
                    .andExpect(jsonPath("$.result.alarms[*].clientAlarmId",
                        containsInAnyOrder(sharedKey.toString(), anotherKey.toString())))
                    .andExpect(jsonPath("$.result.alarms[*].alarmId",
                        containsInAnyOrder(Math.toIntExact(first), Math.toIntExact(second))));
                read(otherToken, path)
                    .andExpect(jsonPath("$.result.alarms.length()").value(1))
                    .andExpect(jsonPath("$.result.alarms[0].alarmId").value(other));
            }
        }

        @Test
        @DisplayName("실패: 요청 키가 없거나 유효하지 않으면 알람을 저장하지 않는다")
        void fail_invalidKey() throws Exception {
            // given
            String token = issue(deviceId);

            // when
            var missing = mockMvc.perform(createRequest(token).header("X-Time-Zone", ZONE));
            var invalid = mockMvc.perform(createRequest(token).header("X-Time-Zone", ZONE)
                .header("Idempotency-Key", "invalid"));

            // then
            missing.andExpect(status().isBadRequest());
            invalid.andExpect(status().isBadRequest());
            read(token, BASE).andExpect(jsonPath("$.result.alarms").isEmpty());
        }

        @Test
        @DisplayName("실패: 시간대가 없거나 잘못된 경우 요청을 거부한다")
        void fail_invalidTimeZone() throws Exception {
            // given
            String token = issue(deviceId);

            // when
            var missing = mockMvc.perform(get(BASE).header(HttpHeaders.AUTHORIZATION, token));
            var invalid = mockMvc.perform(createRequest(token).header("Idempotency-Key", UUID.randomUUID())
                .header("X-Time-Zone", "no/such-zone"));

            // then
            missing.andExpect(status().isBadRequest());
            invalid.andExpect(status().isBadRequest());
            read(token, BASE).andExpect(jsonPath("$.result.alarms").isEmpty());
        }

        @Test
        @DisplayName("성공: 게스트와 회원 토큰 모두 기존 알람 API를 사용한다")
        void success_memberAndGuestTokensUseSharedEndpoints() throws Exception {
            // given
            String installationToken = issue(deviceId);
            var member = members.save(MemberFixture.MEMBER_19.toEntity());
            String memberToken = "Bearer " + jwtProvider.generateAccessToken(member.getId(), member.getRole(), deviceId.toString());
            try {
                // when
                mockMvc.perform(createRequest(memberToken)
                        .header("X-Time-Zone", ZONE).header("Idempotency-Key", UUID.randomUUID()))
                    .andExpect(status().isOk());

                // then
                mockMvc.perform(get(BASE).header(HttpHeaders.AUTHORIZATION, memberToken))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result.alarms.length()").value(1));
                mockMvc.perform(get(BASE + "/sync").header(HttpHeaders.AUTHORIZATION, memberToken))
                    .andExpect(status().isOk());
                mockMvc.perform(post(BASE + "/999/off/checkin").header(HttpHeaders.AUTHORIZATION, memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"occurrenceId\":1,\"deviceId\":\"other\",\"latitude\":37.0,\"longitude\":127.0}"))
                    .andExpect(status().isNotFound());
                read(installationToken, BASE).andExpect(jsonPath("$.result.alarms.length()").value(1));
            } finally {
                jdbc.update("DELETE ao FROM alarm_occurrence ao JOIN alarm a ON ao.alarm_id = a.id WHERE a.member_id = ?", member.getId());
                jdbc.update("DELETE FROM alarm WHERE member_id = ?", member.getId());
                members.delete(member);
            }
        }
    }

    private MockHttpServletRequestBuilder createRequest(String token) throws Exception {
        return post(BASE).header(HttpHeaders.AUTHORIZATION, token).contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsBytes(ALARM));
    }

    private JsonNode create(String token, UUID key) throws Exception {
        var response = mockMvc.perform(createRequest(token).header("X-Time-Zone", ZONE).header("Idempotency-Key", key))
            .andExpect(status().isOk()).andReturn().getResponse();
        return objectMapper.readTree(response.getContentAsByteArray()).required("result");
    }

    private ResultActions read(String token, String path) throws Exception {
        return mockMvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, token).header("X-Time-Zone", ZONE))
            .andExpect(status().isOk());
    }

    private String issue(UUID installation) throws Exception {
        var response = mockMvc.perform(post("/api/v1/auth/guest-login").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsBytes(Map.of("deviceId", installation, "installationSecret", SECRET))))
            .andExpect(status().isOk()).andReturn().getResponse();
        return objectMapper.readTree(response.getContentAsByteArray()).path("result").path("accessToken").asText();
    }
}
