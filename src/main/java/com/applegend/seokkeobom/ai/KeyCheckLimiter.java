package com.applegend.seokkeobom.ai;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 키 확인을 사용자마다 1분에 10번까지만 허용한다 (키를 마구 대입해 보는 것 방지). 서버 한 대 기준, 메모리에만 둔다. */
@Component
public class KeyCheckLimiter {
    static final int MAX_PER_WINDOW = 10;
    static final Duration WINDOW = Duration.ofMinutes(1);

    private final Map<Long, Deque<Instant>> calls = new ConcurrentHashMap<>();
    private final Clock clock;

    public KeyCheckLimiter() {
        this(Clock.systemUTC());
    }

    KeyCheckLimiter(Clock clock) {
        this.clock = clock;
    }

    /** 허용되면 기록하고 true, 한도를 넘었으면 false */
    public boolean tryAcquire(Long userId) {
        Instant now = clock.instant();
        Deque<Instant> q = calls.computeIfAbsent(userId, k -> new ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && !q.peekFirst().isAfter(now.minus(WINDOW))) {
                q.pollFirst();
            }
            if (q.size() >= MAX_PER_WINDOW) {
                return false;
            }
            q.addLast(now);
            return true;
        }
    }
}
