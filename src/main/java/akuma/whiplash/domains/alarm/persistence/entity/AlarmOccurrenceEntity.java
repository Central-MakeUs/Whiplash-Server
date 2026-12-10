package akuma.whiplash.domains.alarm.persistence.entity;


import akuma.whiplash.domains.alarm.domain.constant.OccurrenceStatus;
import akuma.whiplash.global.entity.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Getter
@SuperBuilder
@DynamicInsert
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(
    name = "alarm_occurrence",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uk_alarm_date",
            columnNames = {"alarm_id", "occurrence_date"}
        )
    }
)
public class AlarmOccurrenceEntity extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "alarm_id", nullable = false)
    private AlarmEntity alarm;

    @Column(name = "occurrence_date", nullable = false)
    private LocalDate occurrenceDate;

    @Column(name = "occurrence_time", nullable = false)
    private LocalTime occurrenceTime;

    @Column(name = "scheduled_at", nullable = false)
    private LocalDateTime scheduledAt;

    @Enumerated(EnumType.STRING)
    @Builder.Default
    @Column(name = "status", length = 30, nullable = false)
    private OccurrenceStatus status = OccurrenceStatus.SCHEDULED;

    @Column(name = "deactivated_at")
    private LocalDateTime deactivatedAt;

    @Column(name = "checkin_time")
    private LocalDateTime checkinTime;

    @Column(name = "alarm_ringing", nullable = false)
    private boolean alarmRinging;

    @Column(name = "ringing_count", nullable = false)
    private int ringingCount;

    @Column(name = "reminder_sent", nullable = false)
    private boolean reminderSent;

    public void checkin(LocalDateTime now) {
        this.status = OccurrenceStatus.CHECKIN;
        this.checkinTime = now;
        this.deactivatedAt = now;
        this.alarmRinging = false;
    }

    public void deactivateByPayment(LocalDateTime now) {
        this.status = OccurrenceStatus.PAYMENT;
        this.deactivatedAt = now;
        this.alarmRinging = false;
    }

    public void deactivateByAd(LocalDateTime now) {
        this.status = OccurrenceStatus.WATCH_AD;
        this.deactivatedAt = now;
        this.alarmRinging = false;
    }

    public void markMissed(LocalDateTime now) {
        this.status = OccurrenceStatus.MISSED;
        this.deactivatedAt = now;
        this.alarmRinging = false;
    }

    public int ring() {
        startRinging();
        return ++this.ringingCount;
    }

    public void startRinging() {
        this.status = OccurrenceStatus.RINGING;
        this.alarmRinging = true;
    }

    public void reschedule(LocalDateTime scheduledAt) {
        this.scheduledAt = scheduledAt;
    }

    public void updateReminderSent(boolean reminderSent) {
        this.reminderSent = reminderSent;
    }
}
