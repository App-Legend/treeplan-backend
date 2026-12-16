package com.applegend.seokkeobom.result;

import com.applegend.seokkeobom.auth.Accounts;
import com.applegend.seokkeobom.ai.AiClient;
import com.applegend.seokkeobom.ai.AiException;
import com.applegend.seokkeobom.ai.AiKeyException;
import com.applegend.seokkeobom.ai.GenerationContext;
import com.applegend.seokkeobom.auth.User;
import com.applegend.seokkeobom.auth.UserRepository;
import com.applegend.seokkeobom.category.CatalogService;
import com.applegend.seokkeobom.category.Category;
import com.applegend.seokkeobom.category.ResultTemplate;
import com.applegend.seokkeobom.category.TemplateItem;
import com.applegend.seokkeobom.common.ApiException;
import com.applegend.seokkeobom.common.GenerationStatus;
import com.applegend.seokkeobom.draw.Draw;
import com.applegend.seokkeobom.draw.DrawService;
import com.applegend.seokkeobom.idea.Idea;
import com.applegend.seokkeobom.idea.IdeaService;
import com.applegend.seokkeobom.result.ResultDtos.*;
import com.applegend.seokkeobom.session.SessionEventPublisher;
import com.applegend.seokkeobom.session.SessionService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;

/** 결과물 생성·조회·수정·재생성·삭제 (화면 4~5, 7) */
@Service
public class ResultService {
    private static final Logger log = LoggerFactory.getLogger(ResultService.class);
    private static final int MAX_ITEM_LENGTH = 5000;
    private static final int MAX_FEEDBACK_LENGTH = 300;
    /** 결과물별로 동시 수정을 한 줄로 세우는 자물쇠 (결과물 ID 로 나눠 쓴다) */
    private static final Object[] EDIT_LOCKS = new Object[64];

    static {
        for (int i = 0; i < EDIT_LOCKS.length; i++) EDIT_LOCKS[i] = new Object();
    }

    private final ResultRepository results;
    private final IdeaService ideaService;
    private final DrawService drawService;
    private final CatalogService catalog;
    private final SessionService sessions;
    private final SessionEventPublisher events;
    private final UserRepository users;
    private final AiClient ai;
    private final ObjectMapper objectMapper;
    private final PresenceRegistry presence;

    public ResultService(ResultRepository results, IdeaService ideaService, DrawService drawService,
                         CatalogService catalog, SessionService sessions, SessionEventPublisher events,
                         UserRepository users, AiClient ai, ObjectMapper objectMapper, PresenceRegistry presence) {
        this.presence = presence;
        this.results = results;
        this.ideaService = ideaService;
        this.drawService = drawService;
        this.catalog = catalog;
        this.sessions = sessions;
        this.events = events;
        this.users = users;
        this.ai = ai;
        this.objectMapper = objectMapper;
    }

    /** POST /ideas/{id}/result — 이미 채택된 아이디어면 기존 결과물을 돌려준다. */
    public ResultResponse create(Long ideaId, Long userId) {
        Idea idea = ideaService.require(ideaId);
        sessions.requireActiveMemberAndTouch(idea.getSessionId(), userId);
        if (idea.getStatus() != GenerationStatus.SUCCESS) {
            throw ApiException.conflict("IDEA_NOT_READY", "아이디어 생성이 끝난 뒤에 결과물을 만들 수 있습니다.");
        }
        Category category = catalog.requireCategory(idea.getCategoryId());
        ResultTemplate template = catalog.requireTemplate(category.getTemplateId());
        Draw draw = drawService.require(idea.getDrawId());

        Optional<Result> existing = results.findByIdeaId(ideaId);
        Result result;
        if (existing.isPresent() && !existing.get().isDeleted()) {
            Result current = existing.get();
            if (current.getStatus() == GenerationStatus.SUCCESS) {
                return toResponse(current, idea, userId, null);
            }
            // 실패했거나 오래 멈춘 실행안은 다시 만든다. 지금 만드는 중이면 중복 실행을 막는다.
            Instant now = Instant.now();
            if (results.markGenerating(current.getId(), GenerationStatus.GENERATING, now,
                    now.minus(IdeaService.STALE_GENERATION)) == 0) {
                throw ApiException.conflict("ALREADY_GENERATING", "실행안을 만들고 있어요. 잠시만 기다려 주세요.");
            }
            result = results.findById(current.getId()).orElseThrow();
        } else if (existing.isPresent()) {
            result = existing.get();
            result.revive(userId);
            result = results.save(result);
        } else {
            try {
                result = results.saveAndFlush(new Result(ideaId, idea.getSessionId(), userId, category.getId(),
                        category.getName(), template.getId(), idea.getTitle(), draw.getWords()));
            } catch (DataIntegrityViolationException e) {
                Result other = results.findByIdeaId(ideaId).orElseThrow(() -> e);
                return toResponse(other, idea, userId, null);
            }
        }

        result = runGeneration(result, idea, category, template, draw.getWords(), null, false).result();
        if (result.getStatus() == GenerationStatus.SUCCESS) {
            String author = users.findById(userId).map(User::getName).orElse("팀원");
            events.publish(result.getSessionId(), SessionEventPublisher.RESULT_CREATED, Map.of(
                    "resultId", result.getId(), "title", result.getTitle(), "authorId", userId, "authorName", author));
        }
        return toResponse(result, idea, userId, null);
    }

    public ResultResponse get(Long resultId, Long userId) {
        Result result = requireVisible(resultId, userId);
        return toResponse(result, ideaService.require(result.getIdeaId()), userId, null);
    }

    /**
     * PATCH — 양식 항목 구조는 유지한 채 내용만 바꾼다.
     * baseVersions(선택)에 화면이 마지막으로 본 항목별 수정 횟수를 보내면, 그 사이 다른 사람이 고친 항목은 덮어쓰지 않고
     * 409 STALE_VERSION 과 최신 내용을 돌려준다. 보내지 않으면 마지막 저장이 이긴다.
     */
    public ResultResponse update(Long resultId, Long userId, Map<String, String> changes, Map<String, Integer> baseVersions) {
        Result result = requireVisible(resultId, userId);
        sessions.requireActiveMemberAndTouch(result.getSessionId(), userId);
        if (result.getStatus() != GenerationStatus.SUCCESS) {
            throw ApiException.conflict("RESULT_NOT_READY", "생성이 끝난 결과물만 수정할 수 있습니다.");
        }
        if (changes == null || changes.isEmpty()) {
            throw ApiException.badRequest("NO_CHANGES", "수정할 항목이 없습니다.");
        }
        List<TemplateItem> items = catalog.items(catalog.requireTemplate(result.getTemplateId()));
        Set<String> allowed = new HashSet<>();
        items.forEach(i -> allowed.add(i.key()));
        for (Map.Entry<String, String> e : changes.entrySet()) {
            if (!allowed.contains(e.getKey())) {
                throw ApiException.badRequest("TEMPLATE_MISMATCH", "양식에 없는 항목은 추가할 수 없습니다.");
            }
            if (e.getValue() != null && e.getValue().length() > MAX_ITEM_LENGTH) {
                throw ApiException.badRequest("TOO_LONG", "한 항목은 5000자 이하로 입력해 주세요.");
            }
        }
        Idea idea = ideaService.require(result.getIdeaId());
        ResultResponse response;
        Map<String, Integer> newVersions;
        // 같은 결과물을 동시에 고치는 요청은 한 줄로 세우고(서버 한 대 기준), 그 안에서 최신 상태를 다시 읽어 비교한다.
        synchronized (EDIT_LOCKS[(int) (resultId % EDIT_LOCKS.length)]) {
            Result current = results.findById(resultId).filter(r -> !r.isDeleted())
                    .orElseThrow(() -> ApiException.notFound("RESULT_NOT_FOUND", "결과물을 찾을 수 없습니다. 삭제되었을 수 있어요."));
            Map<String, Integer> versions = readVersions(current.getItemVersionsJson());
            if (baseVersions != null) {
                List<String> stale = changes.keySet().stream()
                        .filter(k -> baseVersions.containsKey(k) && !Objects.equals(baseVersions.get(k), versions.getOrDefault(k, 0)))
                        .toList();
                if (!stale.isEmpty()) {
                    throw ApiException.conflict("STALE_VERSION", "다른 사람이 먼저 고친 항목이 있어요. 최신 내용을 확인한 뒤 다시 저장해 주세요.")
                            .withData(Map.of("staleItems", stale, "current", toResponse(current, idea, userId, null)));
                }
            }
            Map<String, String> body = readBody(current.getBodyJson());
            changes.forEach((k, v) -> {
                body.put(k, v == null ? "" : v);
                versions.merge(k, 1, Integer::sum);
            });
            current.edit(writeBody(orderBy(items, body)), writeVersions(versions));
            current = results.save(current);
            newVersions = versions;
            response = toResponse(current, idea, userId, null);
        }
        publishUpdated(result.getSessionId(), resultId, userId, changes, newVersions);
        return response;
    }

    /** 팀원에게 어떤 항목이 어떻게 바뀌었는지 알린다 (새로고침 없이 반영) */
    private void publishUpdated(Long sessionId, Long resultId, Long userId, Map<String, String> changes,
                                Map<String, Integer> versions) {
        Map<String, Object> changed = new LinkedHashMap<>();
        changes.forEach((k, v) -> changed.put(k, Map.of("content", v == null ? "" : v, "version", versions.getOrDefault(k, 0))));
        String name = users.findById(userId).map(User::getName).orElse("팀원");
        events.publish(sessionId, SessionEventPublisher.RESULT_UPDATED,
                Map.of("resultId", resultId, "byUserId", userId, "byName", name, "items", changed));
    }

    /** 지금 이 결과물을 보거나 고치는 중인 참여자 (30초 안에 다시 알려 온 사람만) */
    public List<PresenceInfo> presence(Long resultId, Long userId) {
        requireVisible(resultId, userId);
        return presence.active(resultId, Instant.now());
    }

    /** 이 세션에서 지금 그 분야 단어 트리를 보고 있는 참여자 (30초 안에 다시 알려 온 사람만) */
    public List<WordPresenceInfo> wordPresence(Long sessionId, Long categoryId, Long userId) {
        sessions.requireMember(sessionId, userId);
        return presence.activeWords(sessionId, categoryId, Instant.now());
    }

    /** POST /results/{id}/regenerate — 세부안 보완. 실패해도 기존 본문은 보존한다. */
    public ResultResponse regenerate(Long resultId, Long userId, String feedback) {
        Result result = requireVisible(resultId, userId);
        sessions.requireActiveMemberAndTouch(result.getSessionId(), userId);
        if (feedback != null && feedback.length() > MAX_FEEDBACK_LENGTH) {
            throw ApiException.badRequest("TOO_LONG", "보완 요청은 300자 이하로 적어 주세요.");
        }
        Instant now = Instant.now();
        int updated = results.markGenerating(result.getId(), GenerationStatus.GENERATING, now,
                now.minus(IdeaService.STALE_GENERATION));
        if (updated == 0) {
            throw ApiException.conflict("ALREADY_GENERATING", "이미 결과물을 다시 만들고 있어요. 잠시만 기다려 주세요.");
        }
        result = results.findById(resultId).orElseThrow();
        Idea idea = ideaService.require(result.getIdeaId());
        Category category = catalog.requireCategory(result.getCategoryId());
        ResultTemplate template = catalog.requireTemplate(result.getTemplateId());
        Outcome outcome = runGeneration(result, idea, category, template, result.getWords(), feedback, true);
        // 기존 본문이 있었는데 보완이 실패한 경우: 본문은 그대로 두고 안내 문구만 응답에 싣는다.
        String notice = (outcome.error() != null && outcome.result().getStatus() == GenerationStatus.SUCCESS)
                ? "보완하지 못해 기존 내용을 유지했어요. " + outcome.error()
                : null;
        return toResponse(outcome.result(), idea, userId, notice);
    }

    public DeleteResponse delete(Long resultId, Long userId) {
        Result result = requireVisible(resultId, userId);
        if (!sessions.isOwner(result.getSessionId(), userId)) {
            throw ApiException.forbidden("NOT_OWNER", "결과물 삭제는 세션 방장만 할 수 있습니다.");
        }
        result.softDelete();
        results.save(result);
        return new DeleteResponse(true);
    }

    /** 내보내기·조회 공통: 존재·삭제 여부와 같은 세션 참여자인지 */
    public Result requireVisible(Long resultId, Long userId) {
        Result result = results.findById(resultId)
                .filter(r -> !r.isDeleted())
                .orElseThrow(() -> ApiException.notFound("RESULT_NOT_FOUND", "결과물을 찾을 수 없습니다. 삭제되었을 수 있어요."));
        sessions.requireMember(result.getSessionId(), userId);
        return result;
    }

    public List<ResultItem> itemsOf(Result result) {
        List<TemplateItem> items = catalog.items(catalog.requireTemplate(result.getTemplateId()));
        Map<String, String> body = readBody(result.getBodyJson());
        return items.stream()
                .map(i -> new ResultItem(i.key(), i.label(), i.description(), body.getOrDefault(i.key(), "")))
                .toList();
    }

    // ---------- 내부 ----------

    private record Outcome(Result result, String error) {}

    private Outcome runGeneration(Result result, Idea idea, Category category, ResultTemplate template,
                                 List<String> words, String feedback, boolean isRegeneration) {
        List<TemplateItem> items = catalog.items(template);
        GenerationContext ctx = new GenerationContext(category.getSlug(), category.getName(), words,
                idea.getTitle(), idea.getSummary(), items, template.getAiInstruction(), feedback);
        String error = null;
        ApiException keyProblem = null;
        try {
            Map<String, String> body = ai.generateResult(ctx);
            result.succeed(writeBody(orderBy(items, body)), writeExtras(body, words));
        } catch (AiKeyException e) {
            // 실패 처리는 아래에서 똑같이 하고, 화면이 키 입력창을 다시 열 수 있게 마지막에 오류로 알린다.
            error = e.getMessage();
            keyProblem = ApiException.badRequest("INVALID_AI_KEY", e.getMessage());
        } catch (AiException e) {
            error = e.getMessage();
        } catch (RuntimeException e) {
            log.error("Result generation failed unexpectedly", e);
            error = "결과물을 만드는 중 문제가 생겼습니다. 다시 시도해 주세요.";
        }
        if (error != null) {
            if (isRegeneration) result.restoreAfterFailedRegeneration(error);
            else result.fail(error);
        }
        Result saved = results.save(result);
        if (keyProblem != null) throw keyProblem;
        return new Outcome(saved, error);
    }

    private ResultResponse toResponse(Result r, Idea idea, Long userId, String notice) {
        User author = users.findById(r.getAuthorId()).orElse(null);
        String authorName = author == null ? "알 수 없음" : author.getName();
        boolean saved = author != null && !author.isGuest();
        List<ResultItem> items = itemsOf(r);
        return new ResultResponse(r.getId(), r.getIdeaId(), r.getSessionId(), r.getTitle(), idea.getSummary(),
                r.getCategoryId(), r.getCategoryName(), r.getWords(), items, r.getStatus(), r.getFailureReason(),
                r.isEdited(), r.getCreatedAt(), r.getUpdatedAt(), authorName, sessions.isOwner(r.getSessionId(), userId),
                notice, ai.mode(), saved, saved ? null : Accounts.LOGIN_PROMPT,
                wordReasonsOf(r), improvementQuestionsOf(r), versionsOf(r, items));
    }

    /** 양식의 모든 항목에 대한 수정 횟수(고친 적 없으면 0) */
    private Map<String, Integer> versionsOf(Result r, List<ResultItem> items) {
        Map<String, Integer> stored = readVersions(r.getItemVersionsJson());
        Map<String, Integer> all = new LinkedHashMap<>();
        for (ResultItem i : items) all.put(i.key(), stored.getOrDefault(i.key(), 0));
        return all;
    }

    private Map<String, Integer> readVersions(String json) {
        if (json == null || json.isBlank()) return new LinkedHashMap<>();
        try {
            return objectMapper.readValue(json, new TypeReference<LinkedHashMap<String, Integer>>() {});
        } catch (Exception e) {
            return new LinkedHashMap<>(); // 못 읽으면 처음 상태(모두 0)로 본다
        }
    }

    private String writeVersions(Map<String, Integer> versions) {
        try {
            return objectMapper.writeValueAsString(versions);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** 단어별 연결 이유. 이유가 있는 단어만, 입력 단어 순서대로 */
    public List<ResultDtos.WordReason> wordReasonsOf(Result r) {
        List<String> reasons = readExtras(r).wordReasons();
        List<ResultDtos.WordReason> out = new ArrayList<>();
        for (int i = 0; i < reasons.size() && i < r.getWords().size(); i++) {
            if (!reasons.get(i).isBlank()) out.add(new ResultDtos.WordReason(r.getWords().get(i), reasons.get(i)));
        }
        return out;
    }

    public List<String> improvementQuestionsOf(Result r) {
        return readExtras(r).improvementQuestions();
    }

    private record Extras(List<String> wordReasons, List<String> improvementQuestions) {}

    private Extras readExtras(Result r) {
        if (r.getExtrasJson() == null || r.getExtrasJson().isBlank()) return new Extras(List.of(), List.of());
        try {
            Extras e = objectMapper.readValue(r.getExtrasJson(), Extras.class);
            return new Extras(e.wordReasons() == null ? List.of() : e.wordReasons(),
                    e.improvementQuestions() == null ? List.of() : e.improvementQuestions());
        } catch (Exception e) {
            return new Extras(List.of(), List.of()); // 덧붙임이라 못 읽어도 결과물 조회는 막지 않는다
        }
    }

    /** AI 응답의 덧붙임(단어별 이유·개선 질문)을 저장용 JSON 으로. 아무것도 없으면 null */
    private String writeExtras(Map<String, String> body, List<String> words) {
        List<String> reasons = new ArrayList<>();
        for (int i = 0; i < words.size(); i++) {
            reasons.add(body.getOrDefault(AiClient.WORD_REASON_PREFIX + i, "").strip());
        }
        boolean anyReason = reasons.stream().anyMatch(s -> !s.isEmpty());
        List<String> questions = Arrays.stream(body.getOrDefault(AiClient.QUESTIONS_KEY, "").split("\n"))
                .map(String::strip).filter(s -> !s.isEmpty()).toList();
        if (!anyReason && questions.isEmpty()) return null;
        try {
            return objectMapper.writeValueAsString(new Extras(anyReason ? reasons : List.of(), questions));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static Map<String, String> orderBy(List<TemplateItem> items, Map<String, String> body) {
        Map<String, String> ordered = new LinkedHashMap<>();
        for (TemplateItem i : items) ordered.put(i.key(), body.getOrDefault(i.key(), ""));
        return ordered;
    }

    private Map<String, String> readBody(String json) {
        if (json == null || json.isBlank()) return new LinkedHashMap<>();
        try {
            return objectMapper.readValue(json, new TypeReference<LinkedHashMap<String, String>>() {});
        } catch (Exception e) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "BODY_CORRUPTED", "결과물 내용을 읽지 못했습니다.");
        }
    }

    private String writeBody(Map<String, String> body) {
        try {
            return objectMapper.writeValueAsString(body);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
