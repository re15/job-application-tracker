package com.jobtracker.google;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "google_connections")
@Getter
@Setter
@NoArgsConstructor
public class GoogleConnection {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "google_email")
    private String googleEmail;

    @Column(name = "refresh_token_enc", nullable = false)
    private String refreshTokenEnc;

    @Column(name = "access_token_enc")
    private String accessTokenEnc;

    @Column(name = "access_expires_at")
    private Instant accessExpiresAt;

    @Column(name = "connected_at", nullable = false)
    private Instant connectedAt;
}
