package com.example.videofeedback.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;

/**
 * A channel owner's OAuth grant. Only the encrypted refresh token is persisted; access tokens are
 * requested on demand and kept in memory.
 */
@Entity
@Table(
        name = "channel_oauth_connection",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_channel_oauth_provider", columnNames = {"channel_id", "provider"}))
public class ChannelOAuthConnection {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @Column(name = "channel_id", nullable = false, length = 36)
    private String channelId;

    @Column(name = "provider", nullable = false, length = 40)
    private String provider;

    @Column(name = "encrypted_refresh_token", nullable = false, length = 4096)
    private String encryptedRefreshToken;

    @Column(name = "connected_at", nullable = false)
    private Instant connectedAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ChannelOAuthConnection() {
    }

    public ChannelOAuthConnection(String channelId, String provider,
                                  String encryptedRefreshToken, Instant now) {
        this.channelId = channelId;
        this.provider = provider;
        replaceRefreshToken(encryptedRefreshToken, now);
        this.connectedAt = now;
    }

    public void replaceRefreshToken(String encryptedRefreshToken, Instant now) {
        this.encryptedRefreshToken = encryptedRefreshToken;
        this.updatedAt = now;
    }

    public Long getId() {
        return id;
    }

    public String getChannelId() {
        return channelId;
    }

    public String getProvider() {
        return provider;
    }

    public String getEncryptedRefreshToken() {
        return encryptedRefreshToken;
    }

    public Instant getConnectedAt() {
        return connectedAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
