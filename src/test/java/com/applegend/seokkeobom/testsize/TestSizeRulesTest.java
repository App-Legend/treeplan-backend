package com.applegend.seokkeobom.testsize;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.platform.commons.support.AnnotationSupport;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 모든 테스트 클래스가 크기(@SmallTest / @MediumTest / @LargeTest)를 정확히 하나 달고,
 * 그 크기의 기준(docs/TESTING.md)을 어기지 않는지 확인한다.
 */
@SmallTest
class TestSizeRulesTest {
    private static final Set<String> SIZES = Set.of("small", "medium", "large");

    /** com.applegend.seokkeobom 아래에서 @Test 메서드가 있는(상속 포함) 구체 클래스 */
    private static List<Class<?>> testClasses() throws ClassNotFoundException {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false) {
            @Override
            protected boolean isCandidateComponent(AnnotatedBeanDefinition definition) {
                return definition.getMetadata().isConcrete() && definition.getMetadata().isIndependent();
            }
        };
        scanner.addIncludeFilter((reader, factory) -> reader.getClassMetadata().getClassName().endsWith("Test"));
        List<Class<?>> found = new ArrayList<>();
        for (BeanDefinition bd : scanner.findCandidateComponents("com.applegend.seokkeobom")) {
            Class<?> type = Class.forName(bd.getBeanClassName());
            if (hasTestMethod(type)) found.add(type);
        }
        return found;
    }

    private static boolean hasTestMethod(Class<?> type) {
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (AnnotationSupport.isAnnotated(m, Test.class)) return true;
            }
        }
        return false;
    }

    private static Set<String> sizesOf(Class<?> type) {
        Set<String> sizes = new TreeSet<>();
        for (Tag tag : AnnotationSupport.findRepeatableAnnotations(type, Tag.class)) {
            if (SIZES.contains(tag.value())) sizes.add(tag.value());
        }
        return sizes;
    }

    private static boolean isRealPortOrDocker(Class<?> type) {
        SpringBootTest boot = AnnotationSupport.findAnnotation(type, SpringBootTest.class).orElse(null);
        boolean realPort = boot != null && boot.webEnvironment() != SpringBootTest.WebEnvironment.MOCK;
        return realPort || AnnotationSupport.isAnnotated(type, Testcontainers.class);
    }

    @Test
    void scannerFindsTheTestSuite() throws Exception {
        assertThat(testClasses()).hasSizeGreaterThan(10).contains(TestSizeRulesTest.class);
    }

    @Test
    void everyTestClassHasExactlyOneSize() throws Exception {
        List<String> broken = new ArrayList<>();
        for (Class<?> type : testClasses()) {
            Set<String> sizes = sizesOf(type);
            if (sizes.size() != 1) broken.add(type.getName() + " " + sizes);
        }
        assertThat(broken).as("크기(@SmallTest/@MediumTest/@LargeTest)가 없거나 둘 이상인 테스트").isEmpty();
    }

    @Test
    void smallTestsDoNotStartSpringOrContainers() throws Exception {
        List<String> broken = new ArrayList<>();
        for (Class<?> type : testClasses()) {
            if (!sizesOf(type).contains("small")) continue;
            if (AnnotationSupport.isAnnotated(type, SpringBootTest.class) || isRealPortOrDocker(type)) {
                broken.add(type.getName());
            }
        }
        assertThat(broken).as("Small 인데 스프링·실제 포트·Docker 를 쓰는 테스트").isEmpty();
    }

    @Test
    void mediumTestsDoNotUseRealPortsOrContainers() throws Exception {
        List<String> broken = new ArrayList<>();
        for (Class<?> type : testClasses()) {
            if (sizesOf(type).contains("medium") && isRealPortOrDocker(type)) broken.add(type.getName());
        }
        assertThat(broken).as("Medium 인데 실제 포트·Docker 를 쓰는 테스트 (Large 로 옮길 것)").isEmpty();
    }

    @Test
    void realPortAndContainerTestsAreLarge() throws Exception {
        List<String> broken = new ArrayList<>();
        for (Class<?> type : testClasses()) {
            if (isRealPortOrDocker(type) && !sizesOf(type).contains("large")) broken.add(type.getName());
        }
        assertThat(broken).as("실제 포트·Docker 를 쓰는데 Large 가 아닌 테스트").isEmpty();
    }

    @Test
    void sizeAnnotationsAreInheritedTags() {
        for (Class<?> size : List.of(SmallTest.class, MediumTest.class, LargeTest.class)) {
            assertThat(Modifier.isInterface(size.getModifiers())).isTrue();
            assertThat(size.isAnnotationPresent(java.lang.annotation.Inherited.class)).as(size.getSimpleName()).isTrue();
        }
    }
}
