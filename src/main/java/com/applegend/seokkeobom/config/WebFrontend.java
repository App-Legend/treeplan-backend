package com.applegend.seokkeobom.config;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 합친 배포(#32): 프론트 빌드 결과(index.html, assets/…)를 담은 폴더.
 * CI가 src/main/jib/app/web/ 에 넣으면 이미지 안 /app/web 이 되고, WEB_DIR 로 바꿀 수 있다.
 * 폴더에 index.html 이 없으면(로컬·테스트) 화면 내려주기를 켜지 않는다.
 */
public final class WebFrontend {
    /** 서버 안에서 화면 파일을 내려주는 주소. 컨테이너 루트(/…) 요청이 /api/_web/… 로 넘어온다 */
    static final String MOUNT = "/_web";

    private WebFrontend() {
    }

    /** 화면 폴더를 켤 수 있으면 그 경로, 아니면 null */
    static Path resolve(String dir) {
        if (dir == null || dir.isBlank()) {
            return null;
        }
        Path path = Path.of(dir.trim()).toAbsolutePath().normalize();
        return Files.isRegularFile(path.resolve("index.html")) ? path : null;
    }
}
