package com.easypolicy.chat.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** 골격. 경로만 있고 동작은 아직 없다. */
@RestController
public class ChatController {

    @PostMapping("/api/chat/query")
    public ResponseEntity<Void> query() {
        return ResponseEntity.status(HttpStatus.NOT_IMPLEMENTED).build();
    }

    @GetMapping("/api/chat/posts/{postId}/files/{fileId}")
    public ResponseEntity<Void> getFile() {
        return ResponseEntity.status(HttpStatus.NOT_IMPLEMENTED).build();
    }
}
