package com.applegend.seokkeobom.session;

import com.applegend.seokkeobom.testsize.SmallTest;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@SmallTest
class OnlineRegistrySmallTest {
    private final OnlineRegistry registry = new OnlineRegistry();
    private final OnlineRegistry.Member alice = new OnlineRegistry.Member(1L, 10L);

    @Test
    void firstSubscriptionMakesMemberOnline() {
        assertThat(registry.isOnline(1L, 10L)).isFalse();
        assertThat(registry.subscribed(1L, 10L, "ws-a", "sub-1")).isTrue();
        assertThat(registry.isOnline(1L, 10L)).isTrue();
        assertThat(registry.isOnline(2L, 10L)).as("다른 세션에서는 온라인이 아니다").isFalse();
    }

    @Test
    void disconnectThenConfirmMakesMemberOffline() {
        registry.subscribed(1L, 10L, "ws-a", "sub-1");
        assertThat(registry.disconnected("ws-a")).containsExactly(alice);
        assertThat(registry.isOnline(1L, 10L)).as("확정 전(기다리는 동안)에는 아직 온라인").isTrue();
        assertThat(registry.confirmOffline(1L, 10L)).isTrue();
        assertThat(registry.isOnline(1L, 10L)).isFalse();
        assertThat(registry.confirmOffline(1L, 10L)).as("두 번 알리지 않는다").isFalse();
    }

    @Test
    void reconnectWithinGraceKeepsMemberOnlineWithoutNewEvents() {
        registry.subscribed(1L, 10L, "ws-a", "sub-1");
        registry.disconnected("ws-a");
        assertThat(registry.subscribed(1L, 10L, "ws-b", "sub-1")).as("새로고침 뒤 다시 붙어도 온라인 알림을 또 보내지 않는다").isFalse();
        assertThat(registry.confirmOffline(1L, 10L)).as("다시 붙었으므로 오프라인으로 확정하지 않는다").isFalse();
        assertThat(registry.isOnline(1L, 10L)).isTrue();
    }

    @Test
    void closingOneOfTwoTabsKeepsMemberOnline() {
        registry.subscribed(1L, 10L, "ws-a", "sub-1");
        assertThat(registry.subscribed(1L, 10L, "ws-b", "sub-1")).as("두 번째 탭").isFalse();
        assertThat(registry.disconnected("ws-a")).as("탭이 하나 남아 오프라인 후보가 아니다").isEmpty();
        assertThat(registry.confirmOffline(1L, 10L)).isFalse();
        assertThat(registry.disconnected("ws-b")).containsExactly(alice);
    }

    @Test
    void unsubscribeCountsLikeLeavingTheSessionScreen() {
        registry.subscribed(1L, 10L, "ws-a", "sub-1");
        registry.subscribed(2L, 10L, "ws-a", "sub-2");
        assertThat(registry.unsubscribed("ws-a", "sub-1")).containsExactly(alice);
        assertThat(registry.disconnected("ws-a")).containsExactly(new OnlineRegistry.Member(2L, 10L));
        assertThat(registry.disconnected("ws-a")).as("이미 지운 연결").isEmpty();
    }

    @Test
    void duplicateSubscribeFrameIsCountedOnce() {
        registry.subscribed(1L, 10L, "ws-a", "sub-1");
        registry.subscribed(1L, 10L, "ws-a", "sub-1");
        assertThat(registry.disconnected("ws-a")).containsExactly(alice);
    }
}
