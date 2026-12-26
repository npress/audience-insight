package com.example.videofeedback.queue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.videofeedback.domain.Channel;
import com.example.videofeedback.domain.QueueMode;
import com.example.videofeedback.repository.ChannelRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class QueueTopologyManagerTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    @Mock
    private ChannelRepository channels;

    @Mock
    private ChannelTrafficTracker traffic;

    @Mock
    private QueueTopologyAdvisor advisor;

    @Mock
    private RabbitCommentQueuePublisher publisher;

    @Mock
    private CommentQueueListenerManager listeners;

    private QueueTopologyManager manager;
    private Channel channel;

    @BeforeEach
    void setUp() {
        manager = new QueueTopologyManager(channels, traffic, advisor, publisher, listeners,
                Clock.fixed(NOW, ZoneOffset.UTC));
        channel = new Channel("channel-1", "YouTube", "Demo", NOW);
    }

    @Test
    void busyChannelGetsDedicatedQueuesAndListeners() {
        when(channels.findByActiveTrueOrderByWebsiteAscNameAsc()).thenReturn(List.of(channel));
        when(traffic.snapshot("channel-1"))
                .thenReturn(new ChannelTraffic("channel-1", 30, 30, 30, NOW));
        when(advisor.decide(any(), eq(false))).thenReturn(QueueDecision.dedicate("Busy channel"));

        QueueTopologyManager.QueueEvaluationReport report = manager.evaluateAll();

        assertThat(report.promoted()).isEqualTo(1);
        assertThat(channel.getQueueMode()).isEqualTo(QueueMode.DEDICATED);
        verify(publisher).ensureDedicatedQueues("channel-1");
        verify(listeners).startDedicated("channel-1");
        verify(channels).save(channel);
    }

    @Test
    void quietChannelIsDrainedAndFoldedBackToSharedQueues() {
        channel.setQueueMode(QueueMode.DEDICATED, "Busy channel", NOW);
        when(channels.findByActiveTrueOrderByWebsiteAscNameAsc()).thenReturn(List.of(channel));
        when(traffic.snapshot("channel-1"))
                .thenReturn(new ChannelTraffic("channel-1", 1, 1, 1, NOW));
        when(advisor.decide(any(), eq(true))).thenReturn(QueueDecision.keepShared("Quiet channel"));

        QueueTopologyManager.QueueEvaluationReport report = manager.evaluateAll();

        assertThat(report.demoted()).isEqualTo(1);
        assertThat(channel.getQueueMode()).isEqualTo(QueueMode.SHARED);
        verify(listeners).stopDedicated("channel-1");
        verify(publisher).deleteDedicatedQueues("channel-1");
        verify(channels).save(channel);
    }
}
