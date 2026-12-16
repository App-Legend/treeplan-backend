package com.applegend.seokkeobom.result;

import com.applegend.seokkeobom.common.CurrentUser;
import com.applegend.seokkeobom.result.ResultDtos.*;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;

@RestController
public class ResultController {
    private final ResultService resultService;
    private final ExportService exportService;

    public ResultController(ResultService resultService, ExportService exportService) {
        this.resultService = resultService;
        this.exportService = exportService;
    }

    @PostMapping("/ideas/{ideaId}/result")
    public ResultResponse create(@PathVariable Long ideaId) {
        return resultService.create(ideaId, CurrentUser.id());
    }

    @GetMapping("/results/{id}")
    public ResultResponse get(@PathVariable Long id) {
        return resultService.get(id, CurrentUser.id());
    }

    @PatchMapping("/results/{id}")
    public ResultResponse update(@PathVariable Long id, @RequestBody UpdateRequest req) {
        return resultService.update(id, CurrentUser.id(), req == null ? null : req.items(),
                req == null ? null : req.baseVersions());
    }

    /** 지금 이 결과물을 보거나 고치는 중인 참여자(커서). 실시간 알림을 놓쳤을 때 현재 상태를 한 번에 받는다. */
    @GetMapping("/results/{id}/presence")
    public java.util.List<PresenceInfo> presence(@PathVariable Long id) {
        return resultService.presence(id, CurrentUser.id());
    }

    /** 지금 이 분야 단어 트리를 보고 있는 팀원과 가리키는 단어. 트리를 처음 열 때 한 번 받는다. */
    @GetMapping("/sessions/{sessionId}/categories/{categoryId}/presence")
    public java.util.List<WordPresenceInfo> wordPresence(@PathVariable Long sessionId, @PathVariable Long categoryId) {
        return resultService.wordPresence(sessionId, categoryId, CurrentUser.id());
    }

    @PostMapping("/results/{id}/regenerate")
    public ResultResponse regenerate(@PathVariable Long id, @RequestBody(required = false) RegenerateRequest req) {
        return resultService.regenerate(id, CurrentUser.id(), req == null ? null : req.feedback());
    }

    @GetMapping("/results/{id}/export")
    public ResponseEntity<byte[]> export(@PathVariable Long id, @RequestParam("format") String format) {
        ExportService.ExportFile file = exportService.export(id, CurrentUser.id(), format);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(file.filename(), StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.parseMediaType(file.contentType()))
                .body(file.bytes());
    }

    @DeleteMapping("/results/{id}")
    public DeleteResponse delete(@PathVariable Long id) {
        return resultService.delete(id, CurrentUser.id());
    }
}
