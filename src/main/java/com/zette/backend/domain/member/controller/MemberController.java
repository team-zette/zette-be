package com.zette.backend.domain.member.controller;

import com.zette.backend.domain.member.controller.docs.MemberControllerDocs;
import com.zette.backend.domain.member.dto.response.MeResponse;
import com.zette.backend.domain.member.service.MemberAccountDeletionService;
import com.zette.backend.domain.member.service.MemberService;
import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.exception.CommonErrorCode;
import com.zette.backend.global.security.LoginUser;
import com.zette.backend.global.security.SessionSecurityConstants;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.time.Instant;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/me")
public class MemberController implements MemberControllerDocs {

    private final MemberService memberService;
    private final MemberAccountDeletionService memberAccountDeletionService;

    public MemberController(MemberService memberService, MemberAccountDeletionService memberAccountDeletionService) {
        this.memberService = memberService;
        this.memberAccountDeletionService = memberAccountDeletionService;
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

    @Override
    @DeleteMapping
    public ResponseEntity<Void> deleteMyAccount(@LoginUser Long userId, HttpServletRequest request) {
        HttpSession currentSession = request.getSession(false);
        String currentSessionId = currentSession == null ? null : currentSession.getId();
        memberAccountDeletionService.deleteAccount(userId, currentSessionId);
        if (currentSession != null) {
            currentSession.invalidate();
        }
        return ResponseEntity.noContent().build();
    }
}
