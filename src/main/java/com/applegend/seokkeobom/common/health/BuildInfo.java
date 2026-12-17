package com.applegend.seokkeobom.common.health;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 지금 떠 있는 서버가 어느 브랜치·커밋으로 만들어졌는지.
 * 배포 워크플로가 이미지에 APP_BRANCH·APP_REVISION·APP_FRONTEND_REVISION 을 넣는다. 로컬에서는 "local".
 */
@Component
public class BuildInfo {
    private final String branch;
    private final String revision;
    private final String frontendRevision;

    public BuildInfo(
        @Value("${app.build.branch:local}") String branch,
        @Value("${app.build.revision:local}") String revision,
        @Value("${app.build.frontend-revision:none}") String frontendRevision
    ) {
        this.branch = orDefault(branch, "local");
        this.revision = orDefault(revision, "local");
        this.frontendRevision = orDefault(frontendRevision, "none");
    }

    private static String orDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    public String branch() {
        return branch;
    }

    public String revision() {
        return revision;
    }

    public String frontendRevision() {
        return frontendRevision;
    }
}
