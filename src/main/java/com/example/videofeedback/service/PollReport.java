package com.example.videofeedback.service;

public record PollReport(int activeChannels, int sourcesUsed, int fetched, int ingested,
                         int duplicates, int unmatched) {
}
