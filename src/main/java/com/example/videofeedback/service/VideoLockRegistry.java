package com.example.videofeedback.service;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

/**
 * Serialises analysis and publishing for the same video inside this process. Multi-instance
 * deployments should additionally rely on the optimistic lock on {@code Video}.
 */
@Component
public class VideoLockRegistry {

    private final ConcurrentHashMap<String, ReentrantLock> locks = new ConcurrentHashMap<>();

    public <T> T withLock(String videoId, Supplier<T> action) {
        ReentrantLock lock = locks.computeIfAbsent(videoId, key -> new ReentrantLock());
        lock.lock();
        try {
            return action.get();
        } finally {
            lock.unlock();
        }
    }
}
