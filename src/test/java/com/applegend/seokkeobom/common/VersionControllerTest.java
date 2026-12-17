package com.applegend.seokkeobom.common;

import com.applegend.seokkeobom.ApiTestSupport;
import com.applegend.seokkeobom.common.health.BuildInfoHeaderFilter;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/** 배포 버전 표시: /common/version 과 모든 응답의 X-App-Branch·X-App-Revision 헤더 */
class VersionControllerTest extends ApiTestSupport {

    @Test
    void versionIsPublicAndShowsBranchAndRevision() throws Exception {
        MvcResult result = perform(get("/common/version"), null, null, 200);
        JsonNode body = json(result);
        // 테스트에는 배포 환경변수가 없으므로 기본값이 나온다
        assertThat(body.get("branch").asText()).isEqualTo("local");
        assertThat(body.get("revision").asText()).isEqualTo("local");
        assertThat(body.get("frontendRevision").asText()).isEqualTo("none");
    }

    @Test
    void everyResponseCarriesTheVersionHeaders() throws Exception {
        MvcResult ok = perform(get("/common/health"), null, null, 200);
        assertThat(ok.getResponse().getHeader(BuildInfoHeaderFilter.BRANCH_HEADER)).isEqualTo("local");
        assertThat(ok.getResponse().getHeader(BuildInfoHeaderFilter.REVISION_HEADER)).isEqualTo("local");

        // 로그인이 필요한 주소의 401 응답에도 붙는다
        MvcResult unauthorized = perform(get("/sessions/1"), null, null, 401);
        assertThat(unauthorized.getResponse().getHeader(BuildInfoHeaderFilter.BRANCH_HEADER)).isEqualTo("local");
    }
}
