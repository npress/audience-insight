package com.example.videofeedback.service;

import com.example.videofeedback.domain.Channel;
import com.example.videofeedback.repository.ChannelRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Adds and removes social media channels at runtime. Removal is a soft delete so history survives. */
@Service
public class ChannelService {

    private final ChannelRepository channels;
    private final SettingsService settings;
    private final IntervalJobManager jobs;
    private final Clock clock;

    public ChannelService(ChannelRepository channels, SettingsService settings,
                          IntervalJobManager jobs, Clock clock) {
        this.channels = channels;
        this.settings = settings;
        this.jobs = jobs;
        this.clock = clock;
    }

    @Transactional
    public Channel add(String website, String name) {
        return add(website, name, null);
    }

    /**
     * Adds (or reactivates) a channel. A {@code null} interval means the channel follows the global
     * publish cadence; a value overrides it for this channel.
     */
    @Transactional
    public Channel add(String website, String name, Duration publishInterval) {
        String cleanWebsite = Validation.requireText(website, "website", 60);
        String cleanName = Validation.requireText(name, "name", 200);
        if (publishInterval != null) {
            SettingsService.validate(publishInterval);
        }
        Instant now = clock.instant();
        Channel channel = channels.findByName(cleanWebsite, cleanName)
                .map(existing -> {
                    if (!existing.isActive()) {
                        existing.activate(now);
                    }
                    return existing;
                })
                .orElseGet(() -> new Channel(UUID.randomUUID().toString(), cleanWebsite, cleanName, now));
        if (publishInterval != null) {
            channel.setPublishInterval(publishInterval, now);
        }
        Channel saved = channels.save(channel);
        jobs.refreshPublishSchedule();
        return saved;
    }

    /** Removes a channel from the pipeline. The row is kept (inactive) so versions and comments stay auditable. */
    @Transactional
    public Channel remove(String channelId) {
        Channel channel = get(channelId);
        if (channel.isActive()) {
            channel.deactivate(clock.instant());
        }
        jobs.refreshPublishSchedule();
        return channel;
    }

    /** Sets a channel-specific republish cadence. */
    @Transactional
    public Channel updatePublishInterval(String channelId, Duration interval) {
        SettingsService.validate(interval);
        Channel channel = get(channelId);
        channel.setPublishInterval(interval, clock.instant());
        jobs.refreshPublishSchedule();
        return channel;
    }

    /** Removes the channel override so the channel follows the global default again. */
    @Transactional
    public Channel clearPublishInterval(String channelId) {
        Channel channel = get(channelId);
        channel.setPublishInterval(null, clock.instant());
        jobs.refreshPublishSchedule();
        return channel;
    }

    @Transactional(readOnly = true)
    public Duration effectivePublishInterval(Channel channel) {
        Duration override = channel.getPublishInterval();
        return override != null ? override : settings.publishInterval();
    }

    @Transactional(readOnly = true)
    public Channel get(String channelId) {
        return channels.findById(channelId)
                .orElseThrow(() -> new NotFoundException("Channel " + channelId + " not found"));
    }

    @Transactional(readOnly = true)
    public List<Channel> list(boolean includeInactive) {
        return includeInactive
                ? channels.findAllByOrderByWebsiteAscNameAsc()
                : channels.findByActiveTrueOrderByWebsiteAscNameAsc();
    }
}
