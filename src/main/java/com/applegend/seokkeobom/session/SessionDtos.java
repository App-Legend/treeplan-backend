package com.applegend.seokkeobom.session;

import jakarta.validation.constraints.NotBlank;

import java.time.Instant;
import java.util.List;

public final class SessionDtos {
    private SessionDtos() {}

    public record CreateSessionRequest(String name) {}
    public record CreateSessionResponse(Long sessionId, String name, String teamCode) {}
    public record JoinRequest(@NotBlank(message = "팀 코드를 입력해 주세요.") String teamCode) {}
    public record JoinResponse(Long sessionId, String name) {}
    /** online: 지금 실시간 채널(세션 화면)에 붙어 있는지. 명단(참여 여부)과는 별개다 */
    public record MemberDto(Long userId, String name, MemberRole role, Instant joinedAt, boolean online) {}
    public record SessionInfo(Long sessionId, String name, String teamCode, SessionStatus status,
                              List<MemberDto> members, MemberRole myRole, Instant lastActivityAt) {}
    /** 히스토리 등에서 보여 주는 참여자 요약 (들어온 순서) */
    public record MemberBrief(Long userId, String name, MemberRole role) {}
    public record CloseResponse(Instant closedAt) {}
    public record LeaveResponse(boolean success) {}
}
