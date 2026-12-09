package com.zette.backend.domain.member.controller;

import com.zette.backend.domain.member.controller.docs.MemberControllerDocs;
import com.zette.backend.domain.member.dto.response.MeResponse;
import com.zette.backend.domain.member.service.MemberService;
import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.exception.CommonErrorCode;
import com.zette.backend.global.security.LoginUser;
import com.zette.backend.global.security.SessionSecurityConstants;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.time.Instant;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/me")
public class MemberController implements MemberControllerDocs {

    private final MemberService memberService;

    public MemberController(MemberService memberService) {
        this.memberService = memberService;
    }

    @Override
    @GetMapping
    public MeResponse getMe(@LoginUser Long userId, HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        Object expiresAt = session == null ? null
                : session.getAttribute(SessionSecurityConstants.ABSOLUTE_EXPIRES_AT_ATTRIBUTE);
        if (!(expiresAt instanceof Long expiry) || expiry <= Instant.now().toEpochMilli()) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED);
        }
        return memberService.getMe(userId, Instant.ofEpochMilli(expiry));
    }
}
