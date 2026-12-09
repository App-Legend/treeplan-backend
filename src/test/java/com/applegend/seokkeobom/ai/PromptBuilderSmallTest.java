package com.applegend.seokkeobom.ai;

import com.applegend.seokkeobom.category.TemplateItem;
import com.applegend.seokkeobom.testsize.SmallTest;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** AI 에 보내는 지시문(프롬프트)에 필요한 정보가 빠짐없이 들어가는지 */
@SmallTest
class PromptBuilderSmallTest {
    private static final List<String> WORDS = List.of("유자", "훈연", "캠핑");
    private static final List<TemplateItem> ITEMS = List.of(
            new TemplateItem("menu", "메뉴 이름", "판매할 메뉴"),
            new TemplateItem("recipe", "레시피", "만드는 순서"));

    private static GenerationContext context(String feedback) {
        return new GenerationContext("food", "음식 개발", WORDS, "유자 훈제 캠핑 꼬치", "캠핑에서 굽는 꼬치",
                ITEMS, "현실적인 원가를 고려한다", feedback);
    }

    @Test
    void ideaPromptNamesCategoryAndAllThreeWords() {
        String prompt = PromptBuilder.ideaPrompt(context(null));

        assertThat(prompt).contains("분야: 음식 개발").contains("유자, 훈연, 캠핑").contains("\"title\"").contains("\"summary\"");
    }

    @Test
    void resultPromptListsEveryTemplateItemAsJsonKey() {
        String prompt = PromptBuilder.resultPrompt(context(null));

        assertThat(prompt)
                .contains("아이디어 제목: 유자 훈제 캠핑 꼬치")
                .contains("현실적인 원가를 고려한다")
                .contains("- \"menu\" (메뉴 이름): 판매할 메뉴")
                .contains("- \"recipe\" (레시피): 만드는 순서")
                // 양식 항목 뒤에 단어별 연결 이유와 개선 질문이 함께 오도록 요청한다
                .contains("\"wordReasons\"").contains("\"improvementQuestions\"")
                .contains("{\"menu\": \"...\", \"recipe\": \"...\", \"wordReasons\": [\"...\", \"...\", \"...\"], "
                        + "\"improvementQuestions\": [\"...\", \"...\"]}");
    }

    @Test
    void resultPromptAddsFeedbackOnlyWhenGiven() {
        assertThat(PromptBuilder.resultPrompt(context(null))).doesNotContain("사용자 보완 요청");
        assertThat(PromptBuilder.resultPrompt(context("   "))).doesNotContain("사용자 보완 요청");
        assertThat(PromptBuilder.resultPrompt(context("  가격을 낮춰 줘 ")))
                .contains("사용자 보완 요청(반드시 반영): 가격을 낮춰 줘\n");
    }

    @Test
    void wordsPromptFromRootShowsNoExistingWordsAndRootPath() {
        WordContext ctx = new WordContext("food", "음식 개발", "재료", List.of(), List.of(), 3, List.of("계절", "지역"));

        String prompt = PromptBuilder.wordsPrompt(ctx);

        assertThat(prompt)
                .contains("지금 가지를 뻗을 단어: 재료 (경로: 재료)")
                .contains("이미 트리에 있는 단어(다시 쓰지 말 것): (없음)")
                .contains("'재료'에서 떠올릴 수 있는 단어 3개")
                .contains("참고할 관점(출발점일 뿐): 계절, 지역");
    }

    @Test
    void wordsPromptFromDeepWordShowsFullPathAndExistingWords() {
        WordContext ctx = new WordContext("food", "음식 개발", "재료", List.of("유자", "유자청"),
                List.of("유자", "유자청", "흑임자"), 2, List.of("식감"));

        String prompt = PromptBuilder.wordsPrompt(ctx);

        assertThat(prompt)
                .contains("지금 가지를 뻗을 단어: 유자청 (경로: 재료 > 유자 > 유자청)")
                .contains("유자, 유자청, 흑임자")
                .contains("'유자청'에서 떠올릴 수 있는 단어 2개");
    }
}
