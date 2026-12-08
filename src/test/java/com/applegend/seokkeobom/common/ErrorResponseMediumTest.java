package com.applegend.seokkeobom.common;

import com.applegend.seokkeobom.ApiTestSupport;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Medium: 스프링 전체에서 잘못된 요청이 500 이 아니라 알맞은 오류 코드로 돌아오는지 (ApiTestSupport 로 Medium) */
class ErrorResponseMediumTest extends ApiTestSupport {

    @Test
    void unknownPathAnswers404NotFound() throws Exception {
        String token = signup();

        assertThat(code(perform(get("/no-such-path"), token, null, 404))).isEqualTo("NOT_FOUND");
    }

    @Test
    void unsupportedMethodAnswers405() throws Exception {
        String token = signup();

        assertThat(code(perform(delete("/categories"), token, null, 405))).isEqualTo("METHOD_NOT_ALLOWED");
    }

    @Test
    void brokenJsonBodyAnswers400BadRequest() throws Exception {
        String token = signup();

        assertThat(code(perform(post("/sessions"), token, "{\"name\": ", 400))).isEqualTo("BAD_REQUEST");
    }

    @Test
    void protectedApiWithoutTokenAnswers401() throws Exception {
        assertThat(code(perform(get("/history"), null, null, 401))).isEqualTo("UNAUTHORIZED");
    }
}
