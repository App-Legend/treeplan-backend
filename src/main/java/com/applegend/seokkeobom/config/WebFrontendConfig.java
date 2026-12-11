package com.applegend.seokkeobom.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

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
        // 배포 직후 옛 화면이 남지 않게 매번 바뀌었는지 묻는다 (안 바뀌었으면 304로 짧게 끝난다)
        registry.addResourceHandler(WebFrontend.MOUNT + "/**")
            .addResourceLocations(dir.toUri().toString())
            .setCacheControl(CacheControl.noCache());
    }
}
