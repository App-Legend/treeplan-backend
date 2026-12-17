package com.applegend.seokkeobom.common.health;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 모든 응답(API·화면 파일·401 포함)에 X-App-Branch, X-App-Revision 헤더를 붙인다.
 * 브라우저 F12 → Network 에서 아무 요청이나 눌러 어느 브랜치·커밋이 배포됐는지 볼 수 있다.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class BuildInfoHeaderFilter extends OncePerRequestFilter {
    public static final String BRANCH_HEADER = "X-App-Branch";
    public static final String REVISION_HEADER = "X-App-Revision";

    private final BuildInfo buildInfo;

    public BuildInfoHeaderFilter(BuildInfo buildInfo) {
        this.buildInfo = buildInfo;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
        response.setHeader(BRANCH_HEADER, buildInfo.branch());
        response.setHeader(REVISION_HEADER, buildInfo.revision());
        chain.doFilter(request, response);
    }
}
