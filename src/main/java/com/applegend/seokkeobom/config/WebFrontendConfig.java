package com.applegend.seokkeobom.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.util.DigestUtils;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Path;

/** 화면 폴더가 있으면 /api/_web/** 에서 그 파일을 내려준다. 주소 넘기기는 RootHealthPathConfig 가 한다 */
@Configuration
public class WebFrontendConfig implements WebMvcConfigurer {
    private final Path dir;

    public WebFrontendConfig(@Value("${app.web.dir:}") String dir) {
        this.dir = WebFrontend.resolve(dir);
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        if (dir == null) {
            return;
        }
        // 배포 직후 옛 화면이 남지 않게 매번 바뀌었는지 묻는다 (안 바뀌었으면 304로 짧게 끝난다).
        // 이미지 도구(Jib)가 파일 수정 시각을 늘 1970-01-01 로 맞추므로 수정 시각(Last-Modified)으로는 판단하지 않는다.
        // 그러면 배포로 내용이 바뀌어도 "안 바뀜(304)"이라 답해, 브라우저가 옛 index.html 로 사라진 JS 를 불러 흰 화면이 된다.
        // 대신 파일 내용으로 만든 ETag 로 판단한다.
        registry.addResourceHandler(WebFrontend.MOUNT + "/**")
            .addResourceLocations(dir.toUri().toString())
            .setCacheControl(CacheControl.noCache())
            .setUseLastModified(false)
            .setEtagGenerator(WebFrontendConfig::contentEtag);
    }

    /** 파일 내용의 MD5. 내용이 같으면 같은 값, 바뀌면 다른 값이다 */
    static String contentEtag(Resource resource) {
        try (InputStream in = resource.getInputStream()) {
            return "\"" + DigestUtils.md5DigestAsHex(in) + "\"";
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
