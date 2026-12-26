package com.example.videofeedback.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.videofeedback.domain.Channel;
import com.example.videofeedback.repository.ChannelRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ChannelServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    @Mock
    private ChannelRepository channels;

    @Mock
    private SettingsService settings;

    @Mock
    private IntervalJobManager jobs;

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private ChannelService service;

    @BeforeEach
    void setUp() {
        service = new ChannelService(channels, settings, jobs, clock);
        when(channels.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(settings.publishInterval()).thenReturn(Duration.ofHours(4));
    }

    @Test
    void addsANewChannelOnTheGlobalCadence() {
        when(channels.findByName("YouTube", "New channel")).thenReturn(Optional.empty());

        Channel channel = service.add("YouTube", "New channel");

        assertThat(channel.getId()).isNotBlank();
        assertThat(channel.getWebsite()).isEqualTo("YouTube");
        assertThat(channel.getName()).isEqualTo("New channel");
        assertThat(channel.isActive()).isTrue();
        assertThat(channel.getPublishInterval()).isNull();
        verify(channels).save(channel);
        verify(jobs).refreshPublishSchedule();
    }

    @Test
    void storesAChannelSpecificCadence() {
        when(channels.findByName("YouTube", "Custom channel")).thenReturn(Optional.empty());

        Channel channel = service.add("YouTube", "Custom channel", Duration.ofHours(1));

        assertThat(channel.getPublishInterval()).isEqualTo(Duration.ofHours(1));
        verify(jobs).refreshPublishSchedule();
    }

    @Test
    void reactivatesAnExistingInactiveChannelAndUpdatesItsCadence() {
        Channel existing = new Channel("channel-1", "YouTube", "Existing", NOW);
        existing.deactivate(NOW);
        when(channels.findByName("YouTube", "Existing")).thenReturn(Optional.of(existing));

        Channel channel = service.add("YouTube", "Existing", Duration.ofMinutes(30));

        assertThat(channel.getId()).isEqualTo("channel-1");
        assertThat(channel.isActive()).isTrue();
        assertThat(channel.getPublishInterval()).isEqualTo(Duration.ofMinutes(30));
        verify(channels).save(existing);
    }

    @Test
    void effectiveCadenceUsesTheOverrideOrTheGlobalDefault() {
        Channel channel = new Channel("channel-1", "YouTube", "Test", NOW);

        assertThat(service.effectivePublishInterval(channel)).isEqualTo(Duration.ofHours(4));

        channel.setPublishInterval(Duration.ofMinutes(30), NOW);
        assertThat(service.effectivePublishInterval(channel)).isEqualTo(Duration.ofMinutes(30));
    }

    @Test
    void updatesAndClearsAChannelCadence() {
        Channel channel = new Channel("channel-1", "YouTube", "Test", NOW);
        when(channels.findById("channel-1")).thenReturn(Optional.of(channel));

        Channel updated = service.updatePublishInterval("channel-1", Duration.ofMinutes(45));
        assertThat(updated.getPublishInterval()).isEqualTo(Duration.ofMinutes(45));

        Channel cleared = service.clearPublishInterval("channel-1");
        assertThat(cleared.getPublishInterval()).isNull();
        verify(jobs, times(2)).refreshPublishSchedule();
    }

    @Test
    void rejectsInvalidIntervalsBeforeTouchingTheRepository() {
        assertThatThrownBy(() -> service.add("YouTube", "New", Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);

        verify(channels, never()).findByName(any(), any());
    }

    @Test
    void unknownChannelIsReportedAsNotFound() {
        when(channels.findById("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.updatePublishInterval("missing", Duration.ofHours(1)))
                .isInstanceOf(NotFoundException.class);

        verify(channels, never()).save(any());
    }
}
