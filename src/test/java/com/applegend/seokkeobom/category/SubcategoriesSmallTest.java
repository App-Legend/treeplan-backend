package com.applegend.seokkeobom.category;

import com.applegend.seokkeobom.testsize.SmallTest;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 카테고리마다 고정된 하위 카테고리(단어 트리의 뿌리)와 예시 단어 */
@SmallTest
class SubcategoriesSmallTest {

    @Test
    void everyCategoryHasThreeRoots() {
        assertThat(Subcategories.BY_CATEGORY.keySet()).containsExactly("food", "program", "contest");
        assertThat(Subcategories.rootsOf("food")).containsExactly("재료", "조리법", "먹는 상황");
        assertThat(Subcategories.rootsOf("program")).containsExactly("사용자", "문제", "기술");
        assertThat(Subcategories.rootsOf("contest")).containsExactly("주제", "대상", "실행 방식");
    }

    @Test
    void everyRootHasTwentyDistinctNonBlankSampleWords() {
        for (String category : Subcategories.BY_CATEGORY.keySet()) {
            for (String root : Subcategories.rootsOf(category)) {
                List<String> words = Subcategories.sampleWords(category, root);
                assertThat(words).as(category + "/" + root).hasSize(20).allMatch(w -> !w.isBlank());
                assertThat(new HashSet<>(words)).as(category + "/" + root + " 중복").hasSize(20);
            }
        }
    }

    @Test
    void unknownCategoryOrRootGivesEmptyLists() {
        assertThat(Subcategories.rootsOf("unknown")).isEmpty();
        assertThat(Subcategories.sampleWords("unknown", "재료")).isEmpty();
        assertThat(Subcategories.sampleWords("food", "없는 뿌리")).isEmpty();
    }

    @Test
    void rootsOfReturnsACopyThatCannotChangeTheCatalog() {
        List<String> roots = Subcategories.rootsOf("food");

        assertThatThrownBy(() -> roots.add("새 뿌리")).isInstanceOf(UnsupportedOperationException.class);
        assertThat(Subcategories.rootsOf("food")).hasSize(3);
    }
}
