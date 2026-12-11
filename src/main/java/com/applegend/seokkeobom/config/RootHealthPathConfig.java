package com.applegend.seokkeobom.config;

import org.apache.catalina.Host;
import org.apache.catalina.valves.rewrite.RewriteValve;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Configuration;

/**
 * 앱은 /api 아래에서 돌지만, 클러스터 probe는 /common/health 를 부른다.
 * /common/health, /common/deploy-demo 두 주소를 /api 아래로 넘긴다.
 * 화면 폴더(WebFrontend)가 있으면 /api 밖의 나머지 주소도 /api/_web/… 로 넘겨 화면 파일을 내려준다.
 */
@Configuration
public class RootHealthPathConfig implements WebServerFactoryCustomizer<TomcatServletWebServerFactory> {
    static final String RULES = "RewriteRule ^/common/(health|deploy-demo)$ /api/common/$1 [L]";

    /** /api 로 시작하지 않는 주소만 화면으로 보낸다. 루트(/)는 index.html */
    static final String WEB_RULES = """
        RewriteCond %{REQUEST_URI} !^/api(/.*)?$
        RewriteRule ^/?$ /api/_web/index.html [L]
        RewriteCond %{REQUEST_URI} !^/api(/.*)?$
        RewriteRule ^/(.+)$ /api/_web/$1 [L]
        """;

    private final boolean web;

    public RootHealthPathConfig(@Value("${app.web.dir:}") String webDir) {
        this.web = WebFrontend.resolve(webDir) != null;
    }

    String rules() {
        return web ? RULES + "\n" + WEB_RULES : RULES;
    }

    @Override
    public void customize(TomcatServletWebServerFactory factory) {
        String rules = rules();
        // context 단계에서는 이미 /api 로 매핑이 끝나므로, 그 앞의 Host 단계에 붙인다.
        factory.addContextCustomizers(context -> {
            Host host = (Host) context.getParent();
            RewriteValve valve = new RewriteValve();
            // 규칙을 읽을 때 Host 정보가 필요하므로 먼저 붙인다
            host.getPipeline().addValve(valve);
            try {
                valve.setConfiguration(rules);
            } catch (Exception e) {
                throw new IllegalStateException("rewrite rule", e);
            }
        });
    }
}
