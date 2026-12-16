package com.applegend.seokkeobom.category;

import com.applegend.seokkeobom.common.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
public class CategoryController {
    private final CatalogService catalog;
    private final WordTreeService trees;
    private final CustomCategoryService customCategories;
    private final PinService pins;

    public CategoryController(CatalogService catalog, WordTreeService trees, CustomCategoryService customCategories,
                              PinService pins) {
        this.catalog = catalog;
        this.trees = trees;
        this.customCategories = customCategories;
        this.pins = pins;
    }

    /** 기본 카테고리 + (로그인했다면) 내가 만든 카테고리 */
    @GetMapping("/categories")
    public List<CatalogService.CategoryDto> list() {
        return catalog.listCategories(CurrentUser.optionalId().orElse(null));
    }

    /** 나만의 카테고리 만들기 (이름 + 하위 카테고리 3개). 로그인한 사용자만 */
    @PostMapping("/categories")
    @ResponseStatus(HttpStatus.CREATED)
    public CustomCategoryService.CategoryDetail create(@RequestBody CustomCategoryService.CreateRequest req) {
        return customCategories.create(CurrentUser.id(), req);
    }

    @PatchMapping("/categories/{id}")
    public CustomCategoryService.CategoryDetail update(@PathVariable Long id,
                                                       @RequestBody CustomCategoryService.CreateRequest req) {
        return customCategories.update(CurrentUser.id(), id, req);
    }

    /** 목록에서 숨긴다. 이전 아이디어·결과물은 그대로 열린다. */
    @DeleteMapping("/categories/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        customCategories.delete(CurrentUser.id(), id);
        return ResponseEntity.noContent().build();
    }

    /** 뿌리(하위 카테고리) 3개와, sessionId가 있으면 그 세션에서 뻗은 단어까지 */
    @GetMapping("/categories/{id}/words")
    public CatalogService.WordTreeDto words(@PathVariable Long id, @RequestParam(required = false) Long sessionId) {
        Long userId = sessionId == null ? CurrentUser.optionalId().orElse(null) : CurrentUser.id();
        return trees.tree(id, sessionId, userId);
    }

    /** 뿌리 또는 단어를 눌러 AI로 가지 뻗기 */
    /**
     * 트리 초기화. keep에 단어를 주거나 keepPinned=true 면(팀이 고정한 단어) 그 단어는 하위 카테고리 바로 아래로 올리고
     * 나머지만 지운다
     */
    @DeleteMapping("/sessions/{sessionId}/categories/{categoryId}/words")
    public WordTreeService.ResetResponse reset(@PathVariable Long sessionId, @PathVariable Long categoryId,
                                               @RequestParam(required = false) List<String> keep,
                                               @RequestParam(defaultValue = "false") boolean keepPinned) {
        return trees.reset(sessionId, categoryId, CurrentUser.id(), keep, keepPinned);
    }

    /** 팀 공용 단어 고정 (세션·분야마다 최대 3개). 바뀌면 참여자 모두에게 WORDS_PINNED 로 알린다 */
    @PostMapping("/sessions/{sessionId}/categories/{categoryId}/pins")
    public PinService.PinsResponse pin(@PathVariable Long sessionId, @PathVariable Long categoryId,
                                       @RequestBody PinService.PinRequest req) {
        return pins.pin(sessionId, categoryId, CurrentUser.id(), req == null ? null : req.word());
    }

    /** 고정 해제. 단어에 / 같은 글자가 있어도 되게 경로 대신 word 파라미터로 받는다 */
    @DeleteMapping("/sessions/{sessionId}/categories/{categoryId}/pins")
    public PinService.PinsResponse unpin(@PathVariable Long sessionId, @PathVariable Long categoryId,
                                         @RequestParam String word) {
        return pins.unpin(sessionId, categoryId, CurrentUser.id(), word);
    }

    @PostMapping("/words/{id}/expand")
    public WordTreeService.ExpandResponse expand(@PathVariable Long id, @RequestBody WordTreeService.ExpandRequest req) {
        return trees.expand(id, CurrentUser.id(), req);
    }
}
