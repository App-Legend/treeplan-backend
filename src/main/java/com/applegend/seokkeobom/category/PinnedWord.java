package com.applegend.seokkeobom.category;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * 세션에서 팀이 함께 고정한 단어. 세션·분야마다 최대 3개이고, 참여자 누구나 고정하거나 해제할 수 있다.
 * 예전에는 고정이 각자의 브라우저에만 있어 동시 편집 중인 팀원에게 보이지 않았다.
 */
@Entity
@Table(name = "pinned_words",
        uniqueConstraints = @UniqueConstraint(name = "uk_pinned_words", columnNames = {"sessionId", "categoryId", "text"}),
        indexes = @Index(name = "idx_pinned_words_session", columnList = "sessionId, categoryId"))
public class PinnedWord {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long sessionId;

    @Column(nullable = false)
    private Long categoryId;

    @Column(nullable = false, length = 100)
    private String text;

    /** 마지막으로 고정한 사람 */
    @Column(nullable = false)
    private Long pinnedBy;

    @Column(nullable = false)
    private Instant createdAt;

    protected PinnedWord() {}

    public PinnedWord(Long sessionId, Long categoryId, String text, Long pinnedBy) {
        this.sessionId = sessionId;
        this.categoryId = categoryId;
        this.text = text;
        this.pinnedBy = pinnedBy;
        this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public Long getSessionId() { return sessionId; }
    public Long getCategoryId() { return categoryId; }
    public String getText() { return text; }
    public Long getPinnedBy() { return pinnedBy; }
}
