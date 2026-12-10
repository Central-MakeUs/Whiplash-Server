package akuma.whiplash.infrastructure.firebase;

import akuma.whiplash.domains.alarm.application.dto.etc.PushTargetDto;
import akuma.whiplash.domains.alarm.application.dto.etc.RingingPushTargetDto;
import akuma.whiplash.infrastructure.firebase.dto.FcmMetricResult;
import akuma.whiplash.infrastructure.firebase.dto.FcmSendResult;
import akuma.whiplash.infrastructure.redis.RedisService;
import com.google.firebase.messaging.AndroidConfig;
import com.google.firebase.messaging.AndroidConfig.Priority;
import com.google.firebase.messaging.ApnsConfig;
import com.google.firebase.messaging.Aps;
import com.google.firebase.messaging.ApsAlert;
import com.google.firebase.messaging.BatchResponse;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.MulticastMessage;
import com.google.firebase.messaging.Notification;
import com.google.firebase.messaging.SendResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class FcmService {

    private static final int FCM_MULTICAST_LIMIT = 500;
    private static final String DEFAULT_TITLE = "TimeBomb";
    private static final String RINGING_BODY = "알람이 울리고 있어요! 앱으로 접속해서 알람을 꺼주세요!";
    private static final String PRE_ALARM_BODY_WITHOUT_ADDRESS = "1시간 뒤 알람이 울릴 예정이에요!";
    private static final String PRE_ALARM_PUSH_TYPE = "ALARM_PRE_NOTIFICATION";
    private static final String RINGING_PUSH_TYPE = "ALARM_RINGING";
    
    private final RedisService redisService;

    /**
     * idempotent: 같은 토큰 재등록이어도 안전하게 동작
     */
    public void registerFcmToken(Long memberId, String deviceId, String fcmToken) {
        redisService.upsertFcmToken(memberId, deviceId, fcmToken);
    }

    /**
     * 사전 알림 멀티캐스트 전송
     * - notification payload와 화면 이동 data를 함께 사용
     * - Android priority=HIGH, iOS apns-priority=10 + content-available=1
     * - 같은 occurrence의 token만 묶어 화면 이동 data가 섞이지 않도록 보장
     * - 전송 성공한 occurrenceId와 회원별 시도 토큰을 수집해 무효 토큰 정리에 사용
     */
    public FcmSendResult sendBulkNotification(List<PushTargetDto> targets) {
        if (targets == null || targets.isEmpty()) {
            return FcmSendResult.builder()
                .successOccurrenceIds(Set.of())
                .invalidTokens(List.of())
                .memberToTokens(Map.of())
                .installationToTokens(Map.of())
                .successCount(0)
                .failedCount(0)
                .build();
        }

        Map<PushDataKey, List<PushTargetDto>> groupedByOccurrence = targets.stream()
            .collect(Collectors.groupingBy(dto -> new PushDataKey(
                PRE_ALARM_PUSH_TYPE, dto.alarmId(), dto.occurrenceId()
            )));

        Set<Long> successOccurrenceIds = new HashSet<>();
        List<String> invalidTokens = new ArrayList<>();
        Map<Long, List<String>> memberToTokens = new HashMap<>();
        Map<UUID, List<String>> installationToTokens = new HashMap<>();

        int totalSuccessCount = 0
          , totalFailureCount = 0;

        for (Map.Entry<PushDataKey, List<PushTargetDto>> entry : groupedByOccurrence.entrySet()) {
            PushDataKey dataKey = entry.getKey();
            List<PushTargetDto> group = dedupByToken(entry.getValue(), PushTargetDto::token);

            for (List<PushTargetDto> batch : partition(group, FCM_MULTICAST_LIMIT)) {
                MulticastMessage message = buildAlarmNotification(
                    batch.stream().map(PushTargetDto::token).toList(), PRE_ALARM_BODY_WITHOUT_ADDRESS,
                    dataKey, Duration.ofMinutes(60)
                );

                try {
                    BatchResponse response = FirebaseMessaging.getInstance().sendEachForMulticast(message);
                    log.info("사전 알림 FCM 멀티캐스트 결과: success={}, failure={}", response.getSuccessCount(), response.getFailureCount());

                    totalSuccessCount += response.getSuccessCount();
                    totalFailureCount += response.getFailureCount();

                    handleSendResult(response.getResponses(), batch, successOccurrenceIds, invalidTokens, memberToTokens, installationToTokens);
                } catch (FirebaseMessagingException e) {
                    log.error("FCM 전송 실패(사전 알림 멀티캐스트 전체)", e);
                }
            }
        }

        return FcmSendResult.builder()
            .successOccurrenceIds(successOccurrenceIds)
            .invalidTokens(invalidTokens)
            .memberToTokens(memberToTokens)
            .installationToTokens(installationToTokens)
            .successCount(totalSuccessCount)
            .failedCount(totalFailureCount)
            .build();
    }

    /**
     * 알람 울릴 때 FCM 푸시 알림 전송
      * @param targets
     */
    public FcmMetricResult sendRingingNotifications(List<RingingPushTargetDto> targets) {
        if (targets == null || targets.isEmpty()) {
            return FcmMetricResult.builder()
                .successCount(0)
                .failedCount(0)
                .build();
        }

        Map<PushDataKey, List<RingingPushTargetDto>> groupedByOccurrence = targets.stream()
            .collect(Collectors.groupingBy(dto -> new PushDataKey(
                RINGING_PUSH_TYPE, dto.alarmId(), dto.occurrenceId()
            )));

        int totalSuccessCount = 0
          , totalFailureCount = 0;

        for (Map.Entry<PushDataKey, List<RingingPushTargetDto>> entry : groupedByOccurrence.entrySet()) {
            PushDataKey dataKey = entry.getKey();
            List<RingingPushTargetDto> group = dedupByToken(entry.getValue(), RingingPushTargetDto::token);

            for (List<RingingPushTargetDto> batch : partition(group, FCM_MULTICAST_LIMIT)) {
                MulticastMessage message = buildAlarmNotification(
                    batch.stream().map(RingingPushTargetDto::token).toList(), RINGING_BODY,
                    dataKey, Duration.ofSeconds(30)
                );

                try {
                    BatchResponse response = FirebaseMessaging.getInstance().sendEachForMulticast(message);
                    log.info("알람 울림 FCM 멀티캐스트 결과: success={}, failure={}", response.getSuccessCount(), response.getFailureCount());

                    totalSuccessCount += response.getSuccessCount();
                    totalFailureCount += response.getFailureCount();

                    handleRingingSendResult(response.getResponses(), batch);
                } catch (FirebaseMessagingException e) {
                    log.error("FCM 전송 실패(알람 울림)", e);
                }
            }
        }

        return FcmMetricResult.builder()
            .successCount(totalSuccessCount)
            .failedCount(totalFailureCount)
            .build();
    }

    private void handleRingingSendResult(
        List<SendResponse> responses,
        List<RingingPushTargetDto> batch
    ) {
        for (int i = 0; i < responses.size(); i++) {
            SendResponse res = responses.get(i);
            RingingPushTargetDto dto = batch.get(i);

            if (!res.isSuccessful()) {
                Exception ex = res.getException();
                FirebaseMessagingException fme = (ex instanceof FirebaseMessagingException) ? (FirebaseMessagingException) ex : null;
                logSendFailure("알람 울림", dto.token(), ex);
                if (fme != null && isTokenInvalid(fme)) {
                    if (dto.memberId() != null) {
                        redisService.removeInvalidToken(dto.memberId(), dto.token());
                    } else if (dto.installationId() != null) {
                        redisService.removeInvalidInstallationFcmToken(dto.installationId().toString(), dto.token());
                    }
                }
            }
        }
    }

    /**
     * FCM 배치 전송 결과 집계
     */
    private void handleSendResult(
        List<SendResponse> responses,
        List<PushTargetDto> batch,
        Set<Long> successOccurrenceIds,
        List<String> invalidTokens,
        Map<Long, List<String>> memberToTokens,
        Map<UUID, List<String>> installationToTokens
    ) {
        for (int i = 0; i < responses.size(); i++) {
            SendResponse res = responses.get(i);
            PushTargetDto dto = batch.get(i);
            if (dto.memberId() != null) {
                memberToTokens.computeIfAbsent(dto.memberId(), k -> new ArrayList<>()).add(dto.token());
            } else if (dto.installationId() != null) {
                installationToTokens.computeIfAbsent(dto.installationId(), k -> new ArrayList<>()).add(dto.token());
            }

            if (res.isSuccessful()) {
                successOccurrenceIds.add(dto.occurrenceId());
            } else {
                Exception ex = res.getException();
                FirebaseMessagingException fme = (ex instanceof FirebaseMessagingException) ? (FirebaseMessagingException) ex : null;
                logSendFailure("사전 알림", dto.token(), ex);

                if (fme != null && isTokenInvalid(fme)) {
                    invalidTokens.add(dto.token());
                }
            }
        }
    }

    private void logSendFailure(String notificationType, String token, Exception ex) {
        FirebaseMessagingException fme = (ex instanceof FirebaseMessagingException) ? (FirebaseMessagingException) ex : null;
        log.warn("FCM 실패({}): token={}, errorCode={}, messagingErrorCode={}, exceptionType={}, causeType={}",
            notificationType, maskToken(token), fme != null ? fme.getErrorCode() : null,
            fme != null ? fme.getMessagingErrorCode() : null,
            ex != null ? ex.getClass().getSimpleName() : "null",
            ex != null && ex.getCause() != null ? ex.getCause().getClass().getSimpleName() : "null");
    }

    private AndroidConfig buildAndroidConfig(Duration ttl, Priority priority) {
        AndroidConfig.Builder builder = AndroidConfig.builder().setPriority(priority);
        if (ttl != null && !ttl.isZero() && !ttl.isNegative()) {
            builder.setTtl(ttl.toMillis());
        }
        return builder.build();
    }

    private MulticastMessage buildAlarmNotification(
        List<String> tokens,
        String body,
        PushDataKey dataKey,
        Duration ttl
    ) {
        return MulticastMessage.builder()
            .addAllTokens(tokens)
            .setNotification(Notification.builder().setTitle(DEFAULT_TITLE).setBody(body).build())
            .putAllData(Map.of(
                "type", dataKey.type(),
                "alarmId", String.valueOf(dataKey.alarmId()),
                "occurrenceId", String.valueOf(dataKey.occurrenceId())
            ))
            .setAndroidConfig(buildAndroidConfig(ttl, Priority.HIGH))
            .setApnsConfig(buildApnsConfigAlert(DEFAULT_TITLE, body, ttl))
            .build();
    }

    // iOS 알림(백그라운드 알림 X, UI에 표시되는 알림)
    private ApnsConfig buildApnsConfigAlert(String title, String body, Duration ttl) {
        ApnsConfig.Builder apns = ApnsConfig.builder()
            .putHeader("apns-push-type", "alert")
            .putHeader("apns-priority", "10")
            .setAps(Aps.builder()
                .setAlert(ApsAlert.builder()
                    .setTitle(title != null ? title : DEFAULT_TITLE)
                    .setBody(body)
                    .build())
                .setSound("default") // IOS 기본 알림 소리
                .build());

        if (ttl != null && !ttl.isZero() && !ttl.isNegative()) {
            long epochSec = (System.currentTimeMillis() + ttl.toMillis()) / 1000;
            apns.putHeader("apns-expiration", String.valueOf(epochSec));
        }
        return apns.build();
    }

    private boolean isTokenInvalid(FirebaseMessagingException e) {
        return MessagingErrorCode.UNREGISTERED.equals(e.getMessagingErrorCode());
    }

    // 같은 FCM 토큰 중복 제거
    private <T> List<T> dedupByToken(List<T> src, Function<T, String> tokenFn) {
        Map<String, T> map = new LinkedHashMap<>();
        for (T d : src) {
            map.putIfAbsent(tokenFn.apply(d), d);
        }
        return new ArrayList<>(map.values());
    }

    private <T> List<List<T>> partition(List<T> list, int size) {
        List<List<T>> result = new ArrayList<>();
        for (int i = 0; i < list.size(); i += size) {
            result.add(list.subList(i, Math.min(i + size, list.size())));
        }
        return result;
    }

    // helper: 토큰 마스킹 (앞 6 + 뒤 4만 노출)
    private String maskToken(String token) {
        if (token == null) return "null";
        int len = token.length();
        if (len <= 10) return "***";
        return token.substring(0, 6) + "..." + token.substring(len - 4);
    }

    private record PushDataKey(String type, Long alarmId, Long occurrenceId) {}
}
