package com.jobtracker.reminder;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "reminders")
@Getter
@Setter
@NoArgsConstructor
public class Reminder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "application_id", nullable = false)
    private Long applicationId;

    @Column(name = "owner_id", nullable = false)
    private Long ownerId;

    @Column(name = "due_at", nullable = false)
    private Instant dueAt;

    @Column(nullable = false)
    private String message;

    @Column(nullable = false)
    private boolean done;

    /** Created by the workflow (e.g. "follow up 7 days after applying") rather than by hand. */
    @Column(nullable = false)
    private boolean automatic;

    @Column(name = "emailed_at")
    private Instant emailedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public Reminder(Long applicationId, Long ownerId, Instant dueAt, String message, boolean automatic) {
        this.applicationId = applicationId;
        this.ownerId = ownerId;
        this.dueAt = dueAt;
        this.message = message;
        this.automatic = automatic;
    }

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
    }
}
