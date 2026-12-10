package com.applegend.seokkeobom.auth;

import jakarta.persistence.EntityManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * 로그인하지 않은 게스트의 작업을 마지막 활동 후 24시간이 지나면 모두 지우는 예약 작업 (API가 아님).
 * 기본은 매시 정각(app.guest.cleanup-cron)에 돈다. 보존 시간은 app.guest.retention-hours (기본 24).
 *
 * 게스트의 '마지막 활동'은 게스트가 방장인 세션의 마지막 활동 시각 중 가장 늦은 것이고, 세션이 없으면 가입 시각이다.
 * 게스트가 로그인·가입하면 세션·추출·아이디어·결과물이 계정으로 옮겨지므로(GuestMergeService) 계정의 데이터는 지워지지 않고,
 * 비어 있는 게스트 껍데기와 토큰만 정리된다.
 */
@Component
public class GuestCleanupJob {
    private static final Logger log = LoggerFactory.getLogger(GuestCleanupJob.class);
    /** 한 번에 처리할 게스트 수 (IN 절이 너무 길어지지 않게) */
    private static final int BATCH_SIZE = 200;
    /** 세션이 없는 게스트를 위한 자리 값. 실제 ID 는 1부터라 어떤 행과도 맞지 않는다. */
    private static final List<Long> NO_SESSIONS = List.of(-1L);

    private final EntityManager em;
    private final Duration retention;

    public GuestCleanupJob(EntityManager em, @Value("${app.guest.retention-hours}") long retentionHours) {
        this.em = em;
        this.retention = Duration.ofHours(retentionHours);
    }

    @Scheduled(cron = "${app.guest.cleanup-cron}", zone = "Asia/Seoul")
    public void run() {
        int deleted = deleteExpiredGuests(Instant.now());
        if (deleted > 0) log.info("마지막 활동 후 {}시간이 지난 게스트 {}명과 그 작업을 삭제했습니다.", retention.toHours(), deleted);
    }

    /** now 기준으로 보존 시간이 지난 게스트와 그 데이터를 지우고, 지운 게스트 수를 돌려준다. */
    @Transactional
    public int deleteExpiredGuests(Instant now) {
        Instant cutoff = now.minus(retention);
        List<Long> expired = em.createQuery("select u.id from User u where u.guest = true and u.createdAt < :cutoff "
                        + "and not exists (select 1 from IdeaSession s where s.ownerId = u.id and s.lastActivityAt >= :cutoff)",
                Long.class).setParameter("cutoff", cutoff).getResultList();
        for (int from = 0; from < expired.size(); from += BATCH_SIZE) {
            deleteGuests(expired.subList(from, Math.min(from + BATCH_SIZE, expired.size())));
        }
        return expired.size();
    }

    private void deleteGuests(List<Long> guestIds) {
        List<Long> found = em.createQuery("select s.id from IdeaSession s where s.ownerId in :ids", Long.class)
                .setParameter("ids", guestIds).getResultList();
        List<Long> sessionIds = found.isEmpty() ? NO_SESSIONS : found;
        delete("delete from Result r where r.sessionId in :sids or r.authorId in :ids", guestIds, sessionIds);
        delete("delete from Idea i where i.sessionId in :sids or i.userId in :ids", guestIds, sessionIds);
        delete("delete from Draw d where d.sessionId in :sids or d.userId in :ids", guestIds, sessionIds);
        delete("delete from WordNode w where w.sessionId in :sids", guestIds, sessionIds);
        delete("delete from PinnedWord p where p.sessionId in :sids", guestIds, sessionIds);
        delete("delete from SessionMember m where m.sessionId in :sids or m.userId in :ids", guestIds, sessionIds);
        delete("delete from IdeaSession s where s.id in :sids", guestIds, sessionIds);
        delete("delete from RefreshToken t where t.userId in :ids", guestIds, sessionIds);
        delete("delete from User u where u.id in :ids", guestIds, sessionIds);
    }

    private void delete(String jpql, List<Long> guestIds, List<Long> sessionIds) {
        var query = em.createQuery(jpql);
        if (jpql.contains(":ids")) query.setParameter("ids", guestIds);
        if (jpql.contains(":sids")) query.setParameter("sids", sessionIds);
        query.executeUpdate();
    }
}
