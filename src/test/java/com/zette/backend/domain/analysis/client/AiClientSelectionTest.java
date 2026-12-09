package com.zette.backend.domain.analysis.client;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.json.JsonMapper;

/** {@code zette.ai.mode} 설정으로 목업과 실제 AI 서버 클라이언트 중 하나만 뜨는지 확인한다. */
class AiClientSelectionTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(context -> context.getEnvironment().setActiveProfiles("local"))
            .withUserConfiguration(TestConfig.class);

    @Test
    void mockIsDefault() {
        runner.run(context -> assertThat(context)
                .hasSingleBean(AiAnalysisClient.class)
                .getBean(AiAnalysisClient.class)
                .isInstanceOf(MockAiAnalysisClient.class));
    }

    @Test
    void httpModeUsesRealServer() {
        runner.withPropertyValues("zette.ai.mode=http", "zette.ai.base-url=http://127.0.0.1:8001")
                .run(context -> assertThat(context)
                        .hasSingleBean(AiAnalysisClient.class)
                        .getBean(AiAnalysisClient.class)
                        .isInstanceOf(HttpAiAnalysisClient.class));
    }

    /** 설정 파일 기본값: local이 아닌 프로필은 실제 AI 서버를 쓴다. (목업은 local에서만 뜬다) */
    @Test
    void nonLocalProfileDefaultsToHttp() {
        // 테스트는 보통 SPRING_PROFILES_ACTIVE=local로 돌기 때문에, local이 아닌 프로필을 직접 지정한다.
        new ApplicationContextRunner()
                .withPropertyValues("spring.profiles.active=other")
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withUserConfiguration(TestConfig.class)
                .run(context -> assertThat(context)
                        .hasSingleBean(AiAnalysisClient.class)
                        .getBean(AiAnalysisClient.class)
                        .isInstanceOf(HttpAiAnalysisClient.class));
    }

    @Test
    void httpModeNeedsBaseUrl() {
        runner.withPropertyValues("zette.ai.mode=http")
                .run(context -> assertThat(context).hasFailed());
    }

    @Configuration
    @EnableConfigurationProperties(AiClientProperties.class)
    @Import({MockAiAnalysisClient.class, HttpAiAnalysisClient.class})
    static class TestConfig {

        @Bean
        JsonMapper jsonMapper() {
            return JsonMapper.builder().build();
        }
    }
}
