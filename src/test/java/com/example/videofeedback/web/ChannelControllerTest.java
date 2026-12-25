package com.example.videofeedback.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.example.videofeedback.domain.Channel;
import com.example.videofeedback.service.ChannelService;
import com.example.videofeedback.web.dto.ChannelResponse;
import com.example.videofeedback.web.dto.CreateChannelRequest;
import com.example.videofeedback.web.dto.UpdateIntervalRequest;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ChannelControllerTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    @Mock
    private ChannelService channels;

    private ChannelController controller;
    private Channel channel;

    @BeforeEach
    void setUp() {
        controller = new ChannelController(channels);
        channel = new Channel("channel-1", "YouTube", "Test channel", NOW);
    }

    @Test
    void defaultChannelNoticeExplainsTheGlobalDefaultAndHowToChangeIt() {
        when(channels.add("YouTube", "Test channel", null)).thenReturn(channel);
        when(channels.effectivePublishInterval(channel)).thenReturn(Duration.ofHours(4));

        ChannelResponse response = controller.add(
                new CreateChannelRequest("YouTube", "Test channel", null));

        assertThat(response.publishInterval()).isEqualTo(Duration.ofHours(4));
        assertThat(response.publishIntervalSource()).isEqualTo("GLOBAL");
        assertThat(response.notice())
                .contains("4 hours",
                        "PUT /api/channels/channel-1/publish-interval",
                        "PUT /api/config/publish-interval");
    }

    @Test
    void customChannelNoticeShowsTheChannelCadence() {
        channel.setPublishInterval(Duration.ofHours(1), NOW);
        when(channels.add("YouTube", "Test channel", Duration.ofHours(1))).thenReturn(channel);
        when(channels.effectivePublishInterval(channel)).thenReturn(Duration.ofHours(1));

        ChannelResponse response = controller.add(
                new CreateChannelRequest("YouTube", "Test channel", "1h"));

        assertThat(response.publishInterval()).isEqualTo(Duration.ofHours(1));
        assertThat(response.publishIntervalSource()).isEqualTo("CHANNEL");
        assertThat(response.notice()).contains("1 hour", "runs every");
    }

    @Test
    void changingAndClearingAChannelCadenceReturnsTheEffectiveValue() {
        channel.setPublishInterval(Duration.ofMinutes(45), NOW);
        when(channels.updatePublishInterval("channel-1", Duration.ofMinutes(45))).thenReturn(channel);
        when(channels.effectivePublishInterval(channel)).thenReturn(Duration.ofMinutes(45));

        ChannelResponse updated = controller.updatePublishInterval("channel-1",
                new UpdateIntervalRequest("45m"));
        assertThat(updated.publishInterval()).isEqualTo(Duration.ofMinutes(45));
        assertThat(updated.publishIntervalSource()).isEqualTo("CHANNEL");

        channel.setPublishInterval(null, NOW);
        when(channels.clearPublishInterval("channel-1")).thenReturn(channel);
        when(channels.effectivePublishInterval(channel)).thenReturn(Duration.ofHours(4));

        ChannelResponse cleared = controller.clearPublishInterval("channel-1");
        assertThat(cleared.publishInterval()).isEqualTo(Duration.ofHours(4));
        assertThat(cleared.publishIntervalSource()).isEqualTo("GLOBAL");
        assertThat(cleared.notice()).contains("global", "4 hours");
    }
}
