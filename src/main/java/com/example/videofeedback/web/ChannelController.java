package com.example.videofeedback.web;

import com.example.videofeedback.domain.Channel;
import com.example.videofeedback.service.ChannelService;
import com.example.videofeedback.service.DurationParser;
import com.example.videofeedback.web.dto.ChannelResponse;
import com.example.videofeedback.web.dto.CreateChannelRequest;
import com.example.videofeedback.web.dto.UpdateIntervalRequest;
import jakarta.validation.Valid;
import java.time.Duration;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Social channels can be added and removed while the application is running. */
@RestController
@RequestMapping("/api/channels")
public class ChannelController {

    private final ChannelService channels;

    public ChannelController(ChannelService channels) {
        this.channels = channels;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ChannelResponse add(@Valid @RequestBody CreateChannelRequest request) {
        Duration requested = DurationParser.parseOptional(request.publishInterval());
        Channel channel = channels.add(request.website(), request.name(), requested);
        Duration effective = channels.effectivePublishInterval(channel);
        return response(channel, addNotice(channel, effective, channel.getPublishInterval() != null));
    }

    @GetMapping
    public List<ChannelResponse> list(@RequestParam(defaultValue = "false") boolean includeInactive) {
        return channels.list(includeInactive).stream()
                .map(channel -> response(channel, null))
                .toList();
    }

    @GetMapping("/{channelId}")
    public ChannelResponse get(@PathVariable String channelId) {
        return response(channels.get(channelId), null);
    }

    /** Removes the channel from the pipeline (soft delete). History is preserved. */
    @DeleteMapping("/{channelId}")
    public ChannelResponse remove(@PathVariable String channelId) {
        Channel channel = channels.remove(channelId);
        return response(channel, "Channel removed. Re-add the same website and name to reactivate it.");
    }

    /** Overrides the republish cadence for this channel only. */
    @PutMapping("/{channelId}/publish-interval")
    public ChannelResponse updatePublishInterval(@PathVariable String channelId,
                                                 @Valid @RequestBody UpdateIntervalRequest request) {
        Channel channel = channels.updatePublishInterval(channelId,
                DurationParser.parse(request.interval()));
        return response(channel, "Publish interval for this channel is now every "
                + DurationParser.humanize(channels.effectivePublishInterval(channel)) + ".");
    }

    /** Drops the override so the channel follows the global default again. */
    @DeleteMapping("/{channelId}/publish-interval")
    public ChannelResponse clearPublishInterval(@PathVariable String channelId) {
        Channel channel = channels.clearPublishInterval(channelId);
        return response(channel, "Publish interval override removed; this channel now uses the global "
                + "default of every " + DurationParser.humanize(channels.effectivePublishInterval(channel))
                + ".");
    }

    private ChannelResponse response(Channel channel, String notice) {
        return ChannelResponse.from(channel, channels.effectivePublishInterval(channel), notice);
    }

    private static String addNotice(Channel channel, Duration effective, boolean customInterval) {
        String channelPath = "/api/channels/" + channel.getId() + "/publish-interval";
        if (customInterval) {
            return "Channel added. Republication runs every "
                    + DurationParser.humanize(effective)
                    + " for this channel. Change it with PUT " + channelPath
                    + ", or reset it to the global default with DELETE " + channelPath + ".";
        }
        return "Channel added. Republication defaults to every " + DurationParser.humanize(effective)
                + ". Change it for this channel with PUT " + channelPath
                + ", or for all channels with PUT /api/config/publish-interval.";
    }
}
