package com.zette.backend.global.config;

import com.zette.backend.global.security.LoginUserArgumentResolver;
import com.zette.backend.global.security.ActiveUserInterceptor;
import java.util.List;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final LoginUserArgumentResolver loginUserArgumentResolver;
    private final ActiveUserInterceptor activeUserInterceptor;

    public WebConfig(
            LoginUserArgumentResolver loginUserArgumentResolver,
            ActiveUserInterceptor activeUserInterceptor) {
        this.loginUserArgumentResolver = loginUserArgumentResolver;
        this.activeUserInterceptor = activeUserInterceptor;
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(loginUserArgumentResolver);
    }

    @Override
    public void addInterceptors(
            org.springframework.web.servlet.config.annotation.InterceptorRegistry registry) {
        registry.addInterceptor(activeUserInterceptor).addPathPatterns("/api/**");
    }
}
