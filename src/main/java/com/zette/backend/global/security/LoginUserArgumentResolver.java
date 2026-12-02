package com.zette.backend.global.security;

import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.exception.CommonErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.MethodParameter;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/**
 * {@link LoginUser} 파라미터에 사용자 ID를 넣는다.
 *
 * <p>임시 구현: 인증 기능이 없어서 {@code zette.auth.local-user-id} 설정값을 그대로 쓴다.
 * 이 값은 {@code application-local.yaml}에만 있으므로, 로컬이 아닌 환경에서는 항상 {@code 401 UNAUTHENTICATED}가 된다.
 * (설정이 빠졌다고 다른 사용자로 처리되는 일이 없도록 기본값을 두지 않는다.)
 *
 * <p>TODO(인증): 세션에서 로그인 사용자 ID를 꺼내도록 바꾼다. 세션이 없거나 만료되면 같은 예외를 던진다.
 */
@Component
public class LoginUserArgumentResolver implements HandlerMethodArgumentResolver {

    private final Long localUserId;

    public LoginUserArgumentResolver(@Value("${zette.auth.local-user-id:#{null}}") Long localUserId) {
        this.localUserId = localUserId;
    }

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.hasParameterAnnotation(LoginUser.class)
                && (parameter.getParameterType() == Long.class || parameter.getParameterType() == long.class);
    }

    @Override
    public Long resolveArgument(
            MethodParameter parameter,
            ModelAndViewContainer mavContainer,
            NativeWebRequest webRequest,
            WebDataBinderFactory binderFactory) {
        if (localUserId == null) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED);
        }
        return localUserId;
    }
}
