package com.zette.backend.domain.analysis.entity;

/** 반영 대기 변경의 종류. 추가(CREATE)는 아직 만들지 않는다. */
public enum PendingChangeType {
    UPDATE,
    DELETE
}
