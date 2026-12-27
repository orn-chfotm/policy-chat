package com.easypolicy.parsing.service;

import com.easypolicy.global.error.exception.ApplicationException;
import com.easypolicy.parsing.code.ParsingExceptionCode;
import com.easypolicy.parsing.dto.ParseJobResponse;
import com.easypolicy.post.domain.StoredFile;
import com.easypolicy.post.service.PostFileCleaner;
import com.easypolicy.post.service.PostFileStorage;
import com.easypolicy.post.service.PostService;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
@RequiredArgsConstructor
public class ParsingService {

    private static final byte[] PDF_SIGNATURE = "%PDF-".getBytes(StandardCharsets.US_ASCII);
    private static final int MAX_NAME_LENGTH = 255;

    private final PostService postService;
    private final PostFileStorage postFileStorage;
    private final ParseJobService parseJobService;
    private final PostFileCleaner postFileCleaner;

    /**
     * PDF를 저장하고 텍스트 추출 작업을 만든다. 하나라도 받을 수 없으면 모두 저장하지 않는다.
     *
     * @throws ApplicationException {@code PARSING_FILE_NOT_PDF}: PDF가 아닐 때,
     *         {@code POST_NOT_FOUND}: 게시글이 없을 때,
     *         {@code POST_NOT_DRAFT}: 작성 중인 글이 아닐 때,
     *         {@code POST_FILE_COUNT_EXCEEDED}: 게시글의 파일 수 제한을 넘을 때
     */
    public List<ParseJobResponse> upload(Long postId, List<MultipartFile> files) {
        files.forEach(ParsingService::requirePdf);
        List<StoredFile> stored = new ArrayList<>();
        try {
            for (MultipartFile file : files) {
                stored.add(store(file));
            }
            return parseJobService.create(postId, stored);
        } catch (RuntimeException e) {
            postFileCleaner.deleteAll(stored.stream().map(StoredFile::storageKey).toList());
            throw e;
        }
    }

    /**
     * 게시글의 추출 작업을 올린 순서로 조회한다.
     *
     * @throws ApplicationException {@code POST_NOT_FOUND}: 게시글이 없을 때
     */
    public List<ParseJobResponse> getJobs(Long postId) {
        postService.get(postId);
        return parseJobService.getAll(postId);
    }

    /** 실패한 추출 작업을 다시 대기시킨다. 오류는 {@link ParseJobService#retry}와 같다. */
    public ParseJobResponse retry(Long postId, Long jobId) {
        return parseJobService.retry(postId, jobId);
    }

    /** 올린 파일을 지운다. 원본은 DB 반영이 끝난 뒤에 지운다. 오류는 {@link ParseJobService#removeFile}과 같다. */
    public void removeFile(Long postId, Long fileId) {
        parseJobService.removeFile(postId, fileId).ifPresent(key -> postFileCleaner.deleteAll(List.of(key)));
    }

    // 브라우저가 보낸 형식은 믿지 않고 파일 앞부분으로 판단한다
    private static void requirePdf(MultipartFile file) {
        try (InputStream input = file.getInputStream()) {
            if (!Arrays.equals(input.readNBytes(PDF_SIGNATURE.length), PDF_SIGNATURE)) {
                throw new ApplicationException(ParsingExceptionCode.PARSING_FILE_NOT_PDF);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private StoredFile store(MultipartFile file) {
        try (InputStream input = file.getInputStream()) {
            return postFileStorage.store(input, toName(file.getOriginalFilename()), MediaType.APPLICATION_PDF_VALUE);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // 폴더 경로가 붙어 오면 파일 이름만 남긴다. 길면 확장자가 남게 뒤쪽을 쓴다
    private static String toName(String original) {
        String name = original == null ? "" : original.substring(
                Math.max(original.lastIndexOf('/'), original.lastIndexOf('\\')) + 1);
        return name.length() <= MAX_NAME_LENGTH ? name : name.substring(name.length() - MAX_NAME_LENGTH);
    }
}
