package com.easypolicy.chat.service;

import com.easypolicy.board.service.BoardService;
import com.easypolicy.chat.code.ChatExceptionCode;
import com.easypolicy.global.error.exception.ApplicationException;
import com.easypolicy.post.code.PostExceptionCode;
import com.easypolicy.post.domain.StoredFile;
import com.easypolicy.post.service.PostFileService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 채팅 화면에서 여는 원본 파일. */
@Service
@RequiredArgsConstructor
public class ChatFileService {

    private final BoardService boardService;
    private final PostFileService postFileService;

    /**
     * 발행 중인 글의 파일 정보를 조회한다. 발행하지 않은 글이 있는지 알 수 없게 실패 사유를 구별하지 않는다.
     *
     * @throws ApplicationException {@code CHAT_FILE_NOT_FOUND}: 글이 게시판의 활성 글이 아니거나, 이 글의 파일이 아닐 때
     */
    public StoredFile getStored(Long postId, Long fileId) {
        if (!boardService.getActivePostIds().contains(postId)) {
            throw new ApplicationException(ChatExceptionCode.CHAT_FILE_NOT_FOUND);
        }
        try {
            return postFileService.getStored(postId, fileId);
        } catch (ApplicationException e) {
            if (e.getExceptionCode() != PostExceptionCode.POST_FILE_NOT_FOUND) {
                throw e;
            }
            throw new ApplicationException(ChatExceptionCode.CHAT_FILE_NOT_FOUND, e);
        }
    }
}
