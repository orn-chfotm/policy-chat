package com.easypolicy.indexing.controller;

import com.easypolicy.global.response.SuccessResponse;
import com.easypolicy.indexing.dto.IndexingJobResponse;
import com.easypolicy.indexing.service.IndexingService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class IndexingController {

    private final IndexingService indexingService;

    @PostMapping("/api/posts/{id}/publish")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public SuccessResponse<IndexingJobResponse> publish(@PathVariable Long id,
            @RequestHeader("Idempotency-Key") String idempotencyKey) {
        return SuccessResponse.of(indexingService.publish(id, idempotencyKey));
    }

    @GetMapping("/api/jobs/{id}")
    public SuccessResponse<IndexingJobResponse> get(@PathVariable Long id) {
        return SuccessResponse.of(indexingService.get(id));
    }

    @GetMapping("/api/posts/{id}/indexing-jobs")
    public SuccessResponse<List<IndexingJobResponse>> getAll(@PathVariable Long id) {
        return SuccessResponse.of(indexingService.getAll(id));
    }

    @PostMapping("/api/jobs/{id}/retry")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public SuccessResponse<IndexingJobResponse> retry(@PathVariable Long id) {
        return SuccessResponse.of(indexingService.retry(id));
    }
}
