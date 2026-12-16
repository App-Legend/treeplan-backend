package com.applegend.seokkeobom.testsize;

import org.junit.jupiter.api.Tag;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Medium 테스트: 한 프로세스 안에서 스프링 + 테스트 DB(H2 또는 CI의 PostgreSQL)를 띄운다. MockMvc, 127.0.0.1 가짜 서버까지 허용. 실제 포트·Docker 는 쓰지 않는다.
 * 실행: ./gradlew testMedium (기준표는 docs/TESTING.md)
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Inherited
@Tag("medium")
public @interface MediumTest {
}
