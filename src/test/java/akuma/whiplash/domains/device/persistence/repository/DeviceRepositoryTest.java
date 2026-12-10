package akuma.whiplash.domains.device.persistence.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import akuma.whiplash.common.config.PersistenceTest;
import akuma.whiplash.domains.auth.exception.AuthErrorCode;
import akuma.whiplash.domains.device.domain.service.InstallationCommandService;
import akuma.whiplash.domains.device.domain.service.InstallationCommandServiceImpl;
import akuma.whiplash.global.exception.ApplicationException;
import akuma.whiplash.global.util.date.TimeProvider;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import akuma.whiplash.domains.device.persistence.entity.DeviceEntity;
import akuma.whiplash.domains.member.persistence.repository.MemberRepository;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

@PersistenceTest
@Import({InstallationCommandServiceImpl.class, TimeProvider.class})
class DeviceRepositoryTest {

    @Autowired private DeviceRepository devices;
    @Autowired private MemberRepository members;

    @Autowired private InstallationCommandService installations;

    @Nested
    @DisplayName("getVerifiedDevice - 설치 비밀값 검증")
    class GetVerifiedDeviceTest {

        @Test
        @DisplayName("같은 UUID와 비밀값의 등록 재시도는 기존 설치를 반환한다")
        void success() {
            // given
            UUID uuid = UUID.randomUUID();
            String secret = Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[32]);
            var first = installations.getVerifiedDevice(uuid, secret);

            // when
            var retry = installations.getVerifiedDevice(uuid, secret);

            // then
            assertThat(retry.getId()).isEqualTo(first.getId());
        }

        @Test
        @DisplayName("기존 UUID에 비밀값이 설정되지 않았으면 재발급을 거부한다")
        void fail_missingStoredSecret() {
            // given
            UUID uuid = UUID.randomUUID();
            devices.saveAndFlush(DeviceEntity.builder().deviceId(uuid).build());

            // when & then
            assertThatThrownBy(() -> installations.getVerifiedDevice(uuid, "A".repeat(43)))
                .isInstanceOfSatisfying(ApplicationException.class,
                    e -> assertThat(e.getCode()).isEqualTo(AuthErrorCode.INVALID_TOKEN));
        }

        @Test
        @Transactional(propagation = Propagation.NOT_SUPPORTED)
        @DisplayName("같은 UUID에 다른 비밀값이 동시에 등록되면 최초 요청 하나만 성공한다")
        void fail_competingSecrets() throws Exception {
            // given
            UUID uuid = UUID.randomUUID();
            var barrier = new CyclicBarrier(2);
            var executor = Executors.newFixedThreadPool(2);
            try {
                List<Callable<Boolean>> requests = List.of(
                    () -> registerAfterBarrier(uuid, "A".repeat(43), barrier),
                    () -> registerAfterBarrier(uuid, "B".repeat(42) + "A", barrier)
                );

                // when
                var outcomes = executor.invokeAll(requests, 20, TimeUnit.SECONDS);

                // then
                assertThat(List.of(outcomes.get(0).get(), outcomes.get(1).get()))
                    .containsExactlyInAnyOrder(true, false);
                String winningSecret = outcomes.get(0).get() ? "A".repeat(43) : "B".repeat(42) + "A";
                assertThat(installations.getVerifiedDevice(uuid, winningSecret).getDeviceId()).isEqualTo(uuid);
            } finally {
                executor.shutdownNow();
                devices.findByDeviceId(uuid).ifPresent(devices::delete);
            }
        }

        private boolean registerAfterBarrier(UUID uuid, String secret, CyclicBarrier barrier) throws Exception {
            barrier.await(5, TimeUnit.SECONDS);
            try {
                installations.getVerifiedDevice(uuid, secret);
                return true;
            } catch (ApplicationException exception) {
                assertThat(exception.getCode()).isEqualTo(AuthErrorCode.INVALID_TOKEN);
                return false;
            }
        }
    }

    @Nested
    @DisplayName("설치 UUID 저장")
    class SaveTest {

        @Test
        @DisplayName("회원과 FCM 토큰 없이 설치를 저장하고 UUID로 조회한다")
        void success() {
            // given
            UUID deviceId = UUID.randomUUID();
            long memberCount = members.count();

            // when
            var device = devices.saveAndFlush(DeviceEntity.builder().deviceId(deviceId).build());

            // then
            assertThat(devices.findByDeviceId(deviceId)).get()
                .extracting(DeviceEntity::getId).isEqualTo(device.getId());
            assertThat(members.count()).isEqualTo(memberCount);
        }

        @Test
        @DisplayName("같은 UUID로 두 번째 설치를 저장하면 DB 제약이 거부한다")
        void fail_duplicateDeviceId() {
            // given
            UUID deviceId = UUID.randomUUID();
            devices.saveAndFlush(DeviceEntity.builder().deviceId(deviceId).build());

            // when & then
            assertThatThrownBy(() -> devices.saveAndFlush(DeviceEntity.builder().deviceId(deviceId).build()))
                .isInstanceOf(DataIntegrityViolationException.class);
        }
    }
}
