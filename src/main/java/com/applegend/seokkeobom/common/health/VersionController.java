package com.applegend.seokkeobom.common.health;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 배포된 서버의 브랜치·커밋 (로그인 없이 볼 수 있다). 예: {"branch":"main","revision":"801e073…"} */
@RestController
public class VersionController {
    private final BuildInfo buildInfo;

    public VersionController(BuildInfo buildInfo) {
        this.buildInfo = buildInfo;
    }

    @GetMapping("/common/version")
    public Map<String, String> version() {
        return Map.of(
            "branch", buildInfo.branch(),
            "revision", buildInfo.revision(),
            "frontendRevision", buildInfo.frontendRevision());
    }
}
