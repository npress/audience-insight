package com.example.videofeedback.repository;

import com.example.videofeedback.domain.ChannelOAuthConnection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChannelOAuthConnectionRepository
        extends JpaRepository<ChannelOAuthConnection, Long> {

    Optional<ChannelOAuthConnection> findByChannelIdAndProvider(String channelId, String provider);

    List<ChannelOAuthConnection> findByChannelId(String channelId);

    void deleteByChannelIdAndProvider(String channelId, String provider);
}
