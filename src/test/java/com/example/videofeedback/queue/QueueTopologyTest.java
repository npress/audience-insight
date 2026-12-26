package com.example.videofeedback.queue;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.videofeedback.config.AppProperties;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class QueueTopologyTest {

    private final Instant now = Instant.parse("2026-01-01T10:00:00Z");

    @Test
    void queueNamesMapSharedAndDedicatedQueuesBackToTheirStage() {
        assertThat(QueueNames.stageFromQueue(QueueNames.SHARED_EVALUATION))
                .isEqualTo(CommentStage.EVALUATION);
        assertThat(QueueNames.stageFromQueue(QueueNames.SHARED_ACTION))
                .isEqualTo(CommentStage.ACTION);
        assertThat(QueueNames.stageFromQueue(
                QueueNames.dedicatedQueue(CommentStage.ACTION, "channel-1")))
                .isEqualTo(CommentStage.ACTION);
    }

    @Test
    void heuristicPromotesAboveTheThresholdAndFoldsBackBelowTheLowerThreshold() {
        AppProperties properties = new AppProperties();
        properties.getQueues().setPromoteThreshold(10);
        properties.getQueues().setDemoteThreshold(3);
        HeuristicQueueTopologyAdvisor advisor = new HeuristicQueueTopologyAdvisor(properties);

        assertThat(advisor.decide(new ChannelTraffic("channel-1", 12, 12, 12, now), false)
                .dedicated()).isTrue();
        assertThat(advisor.decide(new ChannelTraffic("channel-1", 4, 4, 4, now), true)
                .dedicated()).isTrue();
        assertThat(advisor.decide(new ChannelTraffic("channel-1", 2, 2, 2, now), true)
                .dedicated()).isFalse();
    }
}
