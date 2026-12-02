package com.zette.backend.global.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 컨트롤러 파라미터에 로그인한 사용자의 ID({@code Long})를 넣는다.
 *
 * <pre>{@code
 * public ChecklistResponse getChecklist(@LoginUser Long userId, @PathVariable long checklistId) { ... }
 * }</pre>
 *
 * <p>인증 구현 전까지는 {@link LoginUserArgumentResolver}가 설정값(로컬은 1번 사용자)을 넣는다.
 * 인증이 붙으면 리졸버 내부만 세션 기반으로 바꾸고, 이 어노테이션을 쓰는 컨트롤러는 그대로 둔다.
 */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
public @interface LoginUser {
}
