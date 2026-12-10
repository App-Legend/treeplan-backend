package com.applegend.seokkeobom.category;

import com.applegend.seokkeobom.auth.Accounts;
import com.applegend.seokkeobom.common.ApiException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 사용자가 직접 만드는 카테고리(이름 + 하위 카테고리 3개). 로그인한 사용자만 만들 수 있고, 만든 사람 것만 목록에 보인다.
 * 결과물 양식은 공통 양식을 카테고리마다 복사해 쓴다. 지우면 목록에서만 숨겨(이전 아이디어·결과물은 그대로 열린다).
 */
@Service
public class CustomCategoryService {
    static final int MAX_NAME_LENGTH = 20;
    static final int ROOT_COUNT = 3;
    static final int MAX_CATEGORIES_PER_USER = 10;
    /** 기본 카테고리(1~3) 뒤에 오도록 사용자 카테고리의 정렬 값은 100부터 */
    private static final int SORT_BASE = 100;

    static final List<TemplateItem> GENERIC_ITEMS = List.of(
            new TemplateItem("concept", "콘셉트", "어떤 아이디어인지, 누구를 위한 것인지 한두 문장"),
            new TemplateItem("target_problem", "대상과 문제", "누구의 어떤 문제를 다루는지"),
            new TemplateItem("steps", "실행 단계", "번호를 붙인 단계별 실행 계획"),
            new TemplateItem("caution", "예상 결과와 주의점", "기대하는 결과와 놓치기 쉬운 점"),
            new TemplateItem("reason", "조합 이유",
                    "세 단어가 각각 어떤 역할로 쓰였고 왜 함께 묶였는지 2~3문장으로 설명"));
    static final String GENERIC_INSTRUCTION = """
            사용자가 직접 정한 분야이므로 분야 이름과 하위 카테고리의 뜻을 존중해 쓴다.
            실제로 실행할 수 있는 수준으로 구체적으로 쓰고, 사실이나 통계를 지어내지 않으며 필요한 근거는 '확인 필요'로 표시한다.""";

    public record CreateRequest(String name, List<String> roots) {}
    public record RootDto(Long id, String text) {}
    public record CategoryDetail(Long id, String name, String slug, boolean custom, List<RootDto> roots) {}

    private final CategoryRepository categories;
    private final WordNodeRepository wordNodes;
    private final ResultTemplateRepository templates;
    private final Accounts accounts;
    private final ObjectMapper objectMapper;

    public CustomCategoryService(CategoryRepository categories, WordNodeRepository wordNodes,
                                 ResultTemplateRepository templates, Accounts accounts, ObjectMapper objectMapper) {
        this.categories = categories;
        this.wordNodes = wordNodes;
        this.templates = templates;
        this.accounts = accounts;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public CategoryDetail create(Long userId, CreateRequest req) {
        accounts.requireRegistered(userId, "나만의 카테고리는 로그인한 뒤에 만들 수 있어요.");
        String name = cleanName(req == null ? null : req.name());
        List<String> roots = cleanRoots(req.roots());
        List<Category> mine = categories.findByOwnerIdAndDeletedFalseOrderByIdAsc(userId);
        if (mine.size() >= MAX_CATEGORIES_PER_USER) {
            throw ApiException.conflict("TOO_MANY_CATEGORIES",
                    "카테고리는 " + MAX_CATEGORIES_PER_USER + "개까지 만들 수 있어요. 안 쓰는 카테고리를 지워 주세요.");
        }
        requireUniqueName(name, mine, null);

        ResultTemplate template = templates.save(new ResultTemplate(itemsJson(), GENERIC_INSTRUCTION));
        Category category = categories.save(Category.custom(name, "custom-" + UUID.randomUUID().toString().substring(0, 8),
                template.getId(), userId, SORT_BASE + mine.size()));
        List<WordNode> saved = new ArrayList<>();
        for (String root : roots) saved.add(wordNodes.save(WordNode.root(category.getId(), root)));
        return detail(category, saved);
    }

    @Transactional
    public CategoryDetail update(Long userId, Long categoryId, CreateRequest req) {
        Category category = requireMine(userId, categoryId);
        String name = cleanName(req == null ? null : req.name());
        List<String> roots = cleanRoots(req.roots());
        requireUniqueName(name, categories.findByOwnerIdAndDeletedFalseOrderByIdAsc(userId), categoryId);

        List<WordNode> current = rootsOf(categoryId);
        for (int i = 0; i < ROOT_COUNT; i++) current.get(i).rename(roots.get(i));
        current = wordNodes.saveAll(current);
        category.rename(name);
        return detail(categories.save(category), current);
    }

    @Transactional
    public void delete(Long userId, Long categoryId) {
        Category category = requireMine(userId, categoryId);
        category.markDeleted();
        categories.save(category);
    }

    private Category requireMine(Long userId, Long categoryId) {
        return categories.findById(categoryId)
                .filter(c -> c.isCustom() && c.getOwnerId().equals(userId) && !c.isDeleted())
                .orElseThrow(() -> ApiException.notFound("CATEGORY_NOT_FOUND", "존재하지 않는 카테고리입니다."));
    }

    private List<WordNode> rootsOf(Long categoryId) {
        return wordNodes.findByCategoryIdAndSessionIdIsNullOrderByIdAsc(categoryId).stream()
                .filter(WordNode::isRoot).toList();
    }

    private static CategoryDetail detail(Category c, List<WordNode> roots) {
        return new CategoryDetail(c.getId(), c.getName(), c.getSlug(), true,
                roots.stream().map(r -> new RootDto(r.getId(), r.getText())).toList());
    }

    private String itemsJson() {
        try {
            return objectMapper.writeValueAsString(GENERIC_ITEMS);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private void requireUniqueName(String name, List<Category> mine, Long exceptId) {
        String key = normalize(name);
        boolean builtIn = categories.findByOwnerIdIsNullOrderBySortOrderAsc().stream()
                .anyMatch(c -> normalize(c.getName()).equals(key));
        boolean own = mine.stream().anyMatch(c -> !c.getId().equals(exceptId) && normalize(c.getName()).equals(key));
        if (builtIn || own) {
            throw ApiException.conflict("CATEGORY_NAME_TAKEN", "'" + name + "' 카테고리가 이미 있어요. 다른 이름을 써 주세요.");
        }
    }

    private static String cleanName(String raw) {
        String name = raw == null ? "" : raw.strip();
        if (name.isEmpty() || name.length() > MAX_NAME_LENGTH) {
            throw ApiException.badRequest("VALIDATION", "카테고리 이름은 1~" + MAX_NAME_LENGTH + "자로 입력해 주세요.");
        }
        return name;
    }

    private static List<String> cleanRoots(List<String> raw) {
        List<String> roots = raw == null ? List.of() : raw.stream().map(r -> r == null ? "" : r.strip()).toList();
        if (roots.size() != ROOT_COUNT || roots.stream().anyMatch(r -> r.isEmpty() || r.length() > MAX_NAME_LENGTH)) {
            throw ApiException.badRequest("VALIDATION",
                    "하위 카테고리는 " + ROOT_COUNT + "개를 각각 1~" + MAX_NAME_LENGTH + "자로 입력해 주세요.");
        }
        Set<String> distinct = roots.stream().map(CustomCategoryService::normalize).collect(Collectors.toSet());
        if (distinct.size() != ROOT_COUNT) {
            throw ApiException.badRequest("VALIDATION", "하위 카테고리 이름이 서로 겹치지 않게 써 주세요.");
        }
        return roots;
    }

    private static String normalize(String s) {
        return s.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }
}
