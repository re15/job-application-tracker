package com.jobtracker.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public record AppProperties(Jwt jwt, Cors cors, Demo demo, List<String> adminEmails, String publicUrl, String apiUrl,
        Reminders reminders, Google google, String tokenEncryptionKey) {

    public record Jwt(String secret, long expiryMinutes) {
    }

    public record Cors(List<String> allowedOrigins) {
    }

    public record Demo(boolean enabled) {
    }

    public record Reminders(boolean schedulerEnabled, long intervalMs, String fromAddress) {
    }

    public record Google(String clientId, String clientSecret, String redirectUri, String authUrl, String tokenUrl,
            String apiUrl, String userinfoUrl, String revokeUrl) {

        public boolean enabled() {
            return clientId != null && !clientId.isBlank() && clientSecret != null && !clientSecret.isBlank();
        }
    }
}
