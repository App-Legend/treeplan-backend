package com.applegend.seokkeobom.testsize;

import org.junit.jupiter.api.Tag;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Small 테스트: 스프링·DB·네트워크·Docker 없이 클래스 하나만 확인한다. 가짜 객체(mock)는 써도 된다.
 * 실행: ./gradlew testSmall (기준표는 docs/TESTING.md)
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Inherited
@Tag("small")
public @interface SmallTest {
}
