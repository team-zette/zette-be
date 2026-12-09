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
 * <p>{@link LoginUserArgumentResolver}가 인증된 세션의 내부 사용자 ID를 넣는다.
 */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
public @interface LoginUser {
}
