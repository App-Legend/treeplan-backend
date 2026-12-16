package com.applegend.seokkeobom.common;

import com.applegend.seokkeobom.testsize.SmallTest;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/** 오류가 나면 화면에 보여 줄 수 있는 코드·문구로 바뀌는지 (스프링 없이 처리기만 호출) */
@SmallTest
class GlobalExceptionHandlerSmallTest {
    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void apiExceptionKeepsItsStatusCodeAndMessage() {
        ResponseEntity<ErrorResponse> res = handler.handleApi(
                new ApiException(HttpStatus.NOT_FOUND, "WORD_NOT_FOUND", "단어를 찾을 수 없습니다."));

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(res.getBody()).isEqualTo(new ErrorResponse("WORD_NOT_FOUND", "단어를 찾을 수 없습니다."));
    }

    @Test
    void duplicateSaveBecomesConflictWithFriendlyMessage() {
        ResponseEntity<ErrorResponse> res = handler.handleConflict(
                new DataIntegrityViolationException("duplicate key value violates unique constraint"));

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(res.getBody().code()).isEqualTo("CONFLICT");
        assertThat(res.getBody().message()).doesNotContain("duplicate key");
    }

    @Test
    void unexpectedErrorHidesInternalDetails() {
        ResponseEntity<ErrorResponse> res = handler.handleUnknown(
                new IllegalStateException("NullPointer at com.applegend.secret.Internal"));

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(res.getBody().code()).isEqualTo("INTERNAL");
        assertThat(res.getBody().message()).doesNotContain("NullPointer").doesNotContain("com.applegend");
    }
}
