package com.applegend.seokkeobom.category;

import com.applegend.seokkeobom.ApiTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** POST·PATCH·DELETE /categories — 사용자가 직접 만드는 카테고리 */
class CustomCategoryControllerTest extends ApiTestSupport {

    private static String body(String name, String... roots) {
        StringBuilder sb = new StringBuilder("{\"name\":\"").append(name).append("\",\"roots\":[");
        for (int i = 0; i < roots.length; i++) sb.append(i > 0 ? "," : "").append('"').append(roots[i]).append('"');
        return sb.append("]}").toString();
    }

    private JsonNode create(String token, String name) throws Exception {
        return json(perform(post("/categories"), token, body(name, "재료", "도구", "장면"), 201));
    }

    private boolean listed(String token, long categoryId) throws Exception {
        JsonNode list = json(perform(get("/categories"), token, null, 200));
        return StreamSupport.stream(list.spliterator(), false).anyMatch(c -> c.get("id").asLong() == categoryId);
    }

    @Test
    void createsACategoryWithThreeRootsAndShowsItOnlyToItsOwner() throws Exception {
        String token = signup();
        JsonNode c = create(token, "여행 " + uniqueEmail().substring(0, 6));
        assertThat(c.get("custom").asBoolean()).isTrue();
        assertThat(c.get("roots")).hasSize(3);
        assertThat(c.get("roots").get(0).get("text").asText()).isEqualTo("재료");

        long id = c.get("id").asLong();
        assertThat(listed(token, id)).isTrue();
        assertThat(listed(signup(), id)).isFalse(); // 다른 사용자에게는 보이지 않는다
        assertThat(listed(null, id)).isFalse();     // 로그인하지 않은 사람에게도
        JsonNode mine = json(perform(get("/categories"), token, null, 200));
        assertThat(mine.get(0).get("custom").asBoolean()).isFalse(); // 기본 카테고리가 앞에 온다
    }

    @Test
    void guestsAndAnonymousUsersCannotCreate() throws Exception {
        assertThat(code(perform(post("/categories"), guest(), body("게스트", "가", "나", "다"), 403))).isEqualTo("LOGIN_REQUIRED");
        perform(post("/categories"), null, body("익명", "가", "나", "다"), 401);
    }

    @Test
    void rejectsInvalidNamesAndRoots() throws Exception {
        String token = signup();
        String tooLong = "가".repeat(21);
        for (String bad : new String[] {
                body("", "가", "나", "다"), body(tooLong, "가", "나", "다"), body("이름", "가", "나"),
                body("이름", "가", "나", "다", "라"), body("이름", "가", "", "다"), body("이름", "가", "가", "다"),
                body("이름", "가", " 가 ", "다"), body("이름", tooLong, "나", "다"), "{\"name\":\"이름\"}"}) {
            assertThat(code(perform(post("/categories"), token, bad, 400))).isEqualTo("VALIDATION");
        }
    }

    @Test
    void rejectsADuplicateNameOfABuiltInOrOwnCategory() throws Exception {
        String token = signup();
        assertThat(code(perform(post("/categories"), token, body("음식 개발", "가", "나", "다"), 409))).isEqualTo("CATEGORY_NAME_TAKEN");
        String name = "독서 " + uniqueEmail().substring(0, 6);
        create(token, name);
        assertThat(code(perform(post("/categories"), token, body(name, "가", "나", "다"), 409))).isEqualTo("CATEGORY_NAME_TAKEN");
        create(signup(), name); // 다른 사용자는 같은 이름을 쓸 수 있다
    }

    @Test
    void limitsHowManyCategoriesOneUserCanCreate() throws Exception {
        String token = signup();
        for (int i = 0; i < CustomCategoryService.MAX_CATEGORIES_PER_USER; i++) create(token, "분야" + i);
        assertThat(code(perform(post("/categories"), token, body("하나더", "가", "나", "다"), 409))).isEqualTo("TOO_MANY_CATEGORIES");
    }

    @Test
    void customCategoryWorksFromTheTreeToTheResult() throws Exception {
        String token = signup();
        long categoryId = create(token, "산책 " + uniqueEmail().substring(0, 6)).get("id").asLong();
        long sessionId = createSession(token).get("sessionId").asLong();

        JsonNode tree = tree(token, categoryId, sessionId);
        assertThat(tree.get("groups")).hasSize(3);
        expandFirstRoot(token, categoryId, sessionId);

        long drawId = draw(token, sessionId, categoryId).get("drawId").asLong();
        assertThat(idea(token, drawId).get("status").asText()).isEqualTo("SUCCESS");
        long ideaId = idea(token, drawId).get("ideaId").asLong();
        JsonNode result = result(token, ideaId);
        assertThat(result.get("status").asText()).isEqualTo("SUCCESS");
        assertThat(result.get("categoryName").asText()).startsWith("산책");
        assertThat(result.get("items")).hasSize(CustomCategoryService.GENERIC_ITEMS.size());
    }

    @Test
    void otherUsersCannotUseMyCategoryInTheirOwnSessions() throws Exception {
        String owner = signup();
        long categoryId = create(owner, "비공개 " + uniqueEmail().substring(0, 6)).get("id").asLong();
        long rootId = tree(owner, categoryId, createSession(owner).get("sessionId").asLong()).get("groups").get(0).get("id").asLong();

        String other = signup();
        long otherSession = createSession(other).get("sessionId").asLong();
        perform(get("/categories/" + categoryId + "/words").param("sessionId", String.valueOf(otherSession)), other, null, 404);
        perform(get("/categories/" + categoryId + "/words"), other, null, 404);
        perform(get("/categories/" + categoryId + "/words"), null, null, 404);
        perform(post("/words/" + rootId + "/expand"), other, "{\"sessionId\":" + otherSession + "}", 404);
        perform(post("/sessions/" + otherSession + "/draws"), other, "{\"categoryIds\":[" + categoryId + "]}", 404);
    }

    @Test
    void teammatesCanUseMyCategoryInMySession() throws Exception {
        String owner = signup();
        long categoryId = create(owner, "팀분야 " + uniqueEmail().substring(0, 6)).get("id").asLong();
        JsonNode session = createSession(owner);
        long sessionId = session.get("sessionId").asLong();
        String member = signup();
        join(member, session.get("teamCode").asText());

        assertThat(tree(member, categoryId, sessionId).get("groups")).hasSize(3);
        JsonNode expanded = expandFirstRoot(member, categoryId, sessionId);
        assertThat(expanded.get("words")).isNotEmpty();
    }

    @Test
    void updateRenamesTheCategoryAndItsRoots() throws Exception {
        String token = signup();
        long id = create(token, "수정전 " + uniqueEmail().substring(0, 6)).get("id").asLong();
        String newName = "수정후 " + uniqueEmail().substring(0, 6);
        JsonNode updated = json(perform(patch("/categories/" + id), token, body(newName, "하나", "둘", "셋"), 200));
        assertThat(updated.get("name").asText()).isEqualTo(newName);
        assertThat(updated.get("roots").get(1).get("text").asText()).isEqualTo("둘");

        long sessionId = createSession(token).get("sessionId").asLong();
        assertThat(tree(token, id, sessionId).get("groups").get(2).get("text").asText()).isEqualTo("셋");

        // 남의 카테고리나 기본 카테고리는 고칠 수 없다
        perform(patch("/categories/" + id), signup(), body("뺏기", "가", "나", "다"), 404);
        perform(patch("/categories/" + categoryId(0)), token, body("바꾸기", "가", "나", "다"), 404);
    }

    @Test
    void deleteHidesTheCategoryButKeepsEarlierResultsReadable() throws Exception {
        String token = signup();
        long categoryId = create(token, "지울분야 " + uniqueEmail().substring(0, 6)).get("id").asLong();
        long sessionId = createSession(token).get("sessionId").asLong();
        expandFirstRoot(token, categoryId, sessionId);
        long drawId = draw(token, sessionId, categoryId).get("drawId").asLong();
        long ideaId = idea(token, drawId).get("ideaId").asLong();
        long resultId = result(token, ideaId).get("resultId").asLong();

        perform(delete("/categories/" + categoryId), signup(), null, 404); // 남의 것은 못 지운다
        perform(delete("/categories/" + categoryId), token, null, 204);

        assertThat(listed(token, categoryId)).isFalse();
        perform(post("/sessions/" + sessionId + "/draws"), token, "{\"categoryIds\":[" + categoryId + "]}", 404);
        perform(delete("/categories/" + categoryId), token, null, 404); // 이미 지움
        // 이전에 만든 결과물은 그대로 열린다
        assertThat(json(perform(get("/results/" + resultId), token, null, 200)).get("status").asText()).isEqualTo("SUCCESS");
    }
}
