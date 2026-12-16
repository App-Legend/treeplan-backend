package com.applegend.seokkeobom.testsize;

import org.junit.jupiter.api.Tag;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Large 테스트: 실제 포트로 서버를 띄우거나 Docker 컨테이너(Testcontainers)를 쓴다. 배포 환경과 가장 비슷하게 확인한다.
 * 실행: ./gradlew testLarge (기준표는 docs/TESTING.md)
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Inherited
@Tag("large")
public @interface LargeTest {
}
