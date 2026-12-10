package com.zette.backend.domain.analysis.entity;

/** 반영 대기 변경의 처리 상태. */
public enum PendingChangeStatus {
    PENDING,
    APPLIED,
    DISCARDED
}
