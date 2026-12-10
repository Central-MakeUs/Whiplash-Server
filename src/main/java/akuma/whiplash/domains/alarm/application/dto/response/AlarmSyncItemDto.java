package akuma.whiplash.domains.alarm.application.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Builder;

@Builder
public record AlarmSyncItemDto(
    Long alarmId,

    @JsonInclude(JsonInclude.Include.NON_NULL)
    UUID clientAlarmId,
    String status,
    NextOccurrenceInfo nextOccurrence
) {

    @Builder
    public record NextOccurrenceInfo(
        Long occurrenceId,
        LocalDate scheduledDate,
        String scheduledTime,
        String dayOfWeek,
        String scheduledAtUtc
    ) {
    }
}
