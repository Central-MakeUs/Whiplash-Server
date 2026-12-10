package akuma.whiplash.infrastructure.firebase.dto;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class FcmSendResult {
    private final Set<Long> successOccurrenceIds;          // 적어도 1개 토큰 전송 성공한 occurrence
    private final List<String> invalidTokens;              // 등록 말소 대상 토큰
    private final Map<Long, List<String>> memberToTokens;  // 무효 토큰 정리용 회원별 전송 시도 토큰
    private final Map<UUID, List<String>> installationToTokens;
    private final int successCount;
    private final int failedCount;
}
