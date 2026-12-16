package com.applegend.seokkeobom.common;

import com.fasterxml.jackson.annotation.JsonInclude;

/** data 는 화면이 오류 뒤에 바로 쓸 수 있는 추가 정보(예: 충돌 때의 최신 내용). 없으면 JSON 에 나오지 않는다. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ErrorResponse(String code, String message, Object data) {
    public ErrorResponse(String code, String message) {
        this(code, message, null);
    }
}
