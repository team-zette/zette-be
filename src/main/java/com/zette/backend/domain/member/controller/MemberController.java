package com.zette.backend.domain.member.controller;

import com.zette.backend.domain.member.controller.docs.MemberControllerDocs;
import com.zette.backend.domain.member.service.MemberAccountDeletionService;
import com.zette.backend.global.security.LoginUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MemberController implements MemberControllerDocs {

    private final MemberAccountDeletionService memberAccountDeletionService;

    public MemberController(MemberAccountDeletionService memberAccountDeletionService) {
        this.memberAccountDeletionService = memberAccountDeletionService;
    }

    @DeleteMapping("/api/me")
    @Override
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
