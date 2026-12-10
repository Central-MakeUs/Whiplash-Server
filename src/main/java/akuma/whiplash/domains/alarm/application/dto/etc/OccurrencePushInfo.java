package akuma.whiplash.domains.alarm.application.dto.etc;

import lombok.Builder;

@Builder
public record OccurrencePushInfo(
    Long occurrenceId,
    Long memberId,
    Long alarmId,
    java.util.UUID installationId
) {

    public OccurrencePushInfo(Long occurrenceId, Long memberId, Long alarmId) {
        this(occurrenceId, memberId, alarmId, null);
    }

}
