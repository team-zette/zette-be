package com.zette.backend.global.config;

import com.zette.backend.global.security.LoginUser;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Profile("local")
@Configuration
public class OpenApiConfig {

    static {
        // @LoginUser 파라미터는 서버가 채우는 값이라 Swagger 요청 파라미터에서 숨긴다.
        SpringDocUtils.getConfig().addAnnotationsToIgnore(LoginUser.class);
    }

    @Bean
    public OpenAPI zetteOpenApi() {
        return new OpenAPI().info(new Info()
                .title("Zette Backend API")
                .version("P0")
                .description("로컬 개발용 프론트 API 문서입니다. 내부 AI 분석 API는 포함하지 않습니다."));
    }
}
