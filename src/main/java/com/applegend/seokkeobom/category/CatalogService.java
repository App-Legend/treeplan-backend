package com.applegend.seokkeobom.category;

import com.applegend.seokkeobom.common.ApiException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class CatalogService {
    private final CategoryRepository categories;
    private final WordNodeRepository wordNodes;
    private final ResultTemplateRepository templates;
    private final ObjectMapper objectMapper;

    public CatalogService(CategoryRepository categories, WordNodeRepository wordNodes,
                          ResultTemplateRepository templates, ObjectMapper objectMapper) {
        this.categories = categories;
        this.wordNodes = wordNodes;
        this.templates = templates;
        this.objectMapper = objectMapper;
    }

    /** custom 은 사용자가 직접 만든 카테고리인지 */
    public record CategoryDto(Long id, String name, String slug, boolean custom) {}
    public record WordDto(Long id, String text, List<WordDto> children) {}
    /** 뿌리(하위 카테고리). wordCount는 이 세션에서 뻗은 단어 수, expandCount는 뻗은 횟수, remaining은 더 뻗을 수 있는 횟수 */
    public record WordGroupDto(Long id, String text, int wordCount, int expandCount, int remaining, List<WordDto> children) {}
    /** pinned: 이 세션에서 팀이 함께 고정한 단어 (고정한 순서, 최대 3개) */
    public record WordTreeDto(Long categoryId, String name, int wordCount, int maxExpandsPerRoot, List<WordGroupDto> groups,
                              List<String> pinned) {}

    /** 팀이 정한 기본 카테고리 + (로그인했다면) 내가 만든 카테고리. 다른 사람이 만든 것은 보이지 않는다. */
    public List<CategoryDto> listCategories(Long userId) {
        List<Category> all = new ArrayList<>(categories.findByOwnerIdIsNullOrderBySortOrderAsc());
        if (userId != null) all.addAll(categories.findByOwnerIdAndDeletedFalseOrderByIdAsc(userId));
        return all.stream().map(c -> new CategoryDto(c.getId(), c.getName(), c.getSlug(), c.isCustom())).toList();
    }

    /** 카테고리 ID → 이름. 사용자가 만들었거나 지운 카테고리도 포함한다. (히스토리의 이름 표시용) */
    public Map<Long, String> categoryNames(Collection<Long> ids) {
        Map<Long, String> names = new HashMap<>();
        categories.findAllById(new HashSet<>(ids)).forEach(c -> names.put(c.getId(), c.getName()));
        return names;
    }

    /**
     * 지금 이 요청에서 쓸 수 있는 카테고리. 기본 카테고리는 누구나, 사용자 카테고리는 만든 사람과
     * 만든 사람이 방장인 세션의 참여자(팀원)만 쓸 수 있다. 지운 카테고리는 새로 쓸 수 없다.
     * 다른 사람의 카테고리는 존재 자체를 드러내지 않도록 '없음'으로 답한다.
     */
    public Category requireUsableCategory(Long id, Long userId, Long sessionOwnerId) {
        Category c = requireCategory(id);
        boolean usable = !c.isDeleted()
                && (!c.isCustom() || c.getOwnerId().equals(userId) || c.getOwnerId().equals(sessionOwnerId));
        if (!usable) throw ApiException.notFound("CATEGORY_NOT_FOUND", "존재하지 않는 카테고리입니다.");
        return c;
    }

    public Category requireCategory(Long id) {
        return categories.findById(id)
                .orElseThrow(() -> ApiException.notFound("CATEGORY_NOT_FOUND", "존재하지 않는 카테고리입니다."));
    }

    public WordNode requireNode(Long id) {
        return wordNodes.findById(id)
                .orElseThrow(() -> ApiException.notFound("WORD_NOT_FOUND", "단어를 찾을 수 없습니다. 트리를 새로고침해 주세요."));
    }

    /** 뿌리 3개 + (sessionId가 있으면) 그 세션에서 뻗은 단어를 트리로 묶는다. */
    public WordTreeDto wordTree(Long categoryId, Long sessionId, List<String> pinned) {
        Category category = requireCategory(categoryId);
        List<WordNode> roots = wordNodes.findByCategoryIdAndSessionIdIsNullOrderByIdAsc(categoryId).stream()
                .filter(WordNode::isRoot).toList();
        List<WordNode> words = sessionId == null ? List.of()
                : wordNodes.findByCategoryIdAndSessionIdOrderByIdAsc(categoryId, sessionId);
        Map<Long, List<WordNode>> byParent = new HashMap<>();
        for (WordNode w : words) {
            byParent.computeIfAbsent(w.getParentId(), k -> new ArrayList<>()).add(w);
        }
        List<WordGroupDto> groups = new ArrayList<>();
        for (WordNode root : roots) {
            List<WordNode> rootWords = words.stream().filter(w -> root.getId().equals(w.getRootId())).toList();
            int expands = rootWords.stream().map(WordNode::getExpandNo).filter(Objects::nonNull)
                    .max(Integer::compare).orElse(0);
            groups.add(new WordGroupDto(root.getId(), root.getText(), rootWords.size(), expands,
                    Math.max(0, WordNode.MAX_EXPANDS_PER_ROOT - expands), childrenOf(root.getId(), byParent)));
        }
        return new WordTreeDto(category.getId(), category.getName(), words.size(), WordNode.MAX_EXPANDS_PER_ROOT, groups,
                pinned);
    }

    private static List<WordDto> childrenOf(Long parentId, Map<Long, List<WordNode>> byParent) {
        return byParent.getOrDefault(parentId, List.of()).stream()
                .map(n -> new WordDto(n.getId(), n.getText(), childrenOf(n.getId(), byParent)))
                .toList();
    }

    /** 뽑기 대상: 이 세션의 트리에 있는 단어(뿌리 제외) */
    public List<String> wordPool(Long categoryId, Long sessionId) {
        return wordNodes.findByCategoryIdAndSessionIdOrderByIdAsc(categoryId, sessionId).stream()
                .map(WordNode::getText)
                .distinct()
                .toList();
    }

    public ResultTemplate requireTemplate(Long templateId) {
        return templates.findById(templateId)
                .orElseThrow(() -> ApiException.conflict("TEMPLATE_MISSING", "이 카테고리의 결과물 양식이 준비되지 않았습니다."));
    }

    public List<TemplateItem> items(ResultTemplate template) {
        try {
            return objectMapper.readValue(template.getItemsJson(), new TypeReference<List<TemplateItem>>() {});
        } catch (Exception e) {
            throw new IllegalStateException("결과물 양식 JSON을 읽을 수 없습니다: " + template.getId(), e);
        }
    }
}
