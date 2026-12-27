package com.easypolicy.parsing.service;

import com.easypolicy.global.error.exception.ApplicationException;
import com.easypolicy.parsing.code.ParsingExceptionCode;
import com.easypolicy.parsing.domain.ParseJob;
import com.easypolicy.parsing.domain.ParseJobState;
import com.easypolicy.parsing.dto.ParseJobResponse;
import com.easypolicy.parsing.repository.ParseJobRepository;
import com.easypolicy.post.code.PostExceptionCode;
import com.easypolicy.post.domain.StoredFile;
import com.easypolicy.post.dto.DraftChunk;
import com.easypolicy.post.service.ChunkService;
import com.easypolicy.post.service.ParsingJobEraser;
import com.easypolicy.post.service.ParsingStatusChecker;
import com.easypolicy.post.service.PostFileService;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 텍스트 추출 작업의 상태를 짧은 트랜잭션으로 바꾼다. 추출은 이 트랜잭션 밖에서 한다. */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class ParseJobService implements ParsingStatusChecker, ParsingJobEraser {

    private final ParseJobRepository parseJobRepository;
    private final PostFileService postFileService;
    private final ChunkService chunkService;

    /** 저장한 파일을 게시글에 등록하고 파일마다 대기 작업을 만든다. 오류는 {@link PostFileService#register}와 같다. */
    @Transactional
    public List<ParseJobResponse> create(Long postId, List<StoredFile> files) {
        List<ParseJob> jobs = postFileService.register(postId, files).stream()
                .map(fileId -> ParseJob.create(postId, fileId))
                .toList();
        return parseJobRepository.saveAll(jobs).stream().map(ParseJobResponse::from).toList();
    }

    /** 게시글의 작업을 만든 순서로 조회한다. 게시글이 없으면 빈 목록이다. */
    public List<ParseJobResponse> getAll(Long postId) {
        return parseJobRepository.findByPostIdOrderByIdAsc(postId).stream().map(ParseJobResponse::from).toList();
    }

    /**
     * 실패한 작업을 다시 대기시킨다. 승인한 글에 초안이 붙지 않게 게시글을 잠근다.
     *
     * @throws ApplicationException {@code POST_NOT_FOUND}: 게시글이 없을 때,
     *         {@code POST_NOT_DRAFT}: 작성 중인 글이 아닐 때,
     *         {@code PARSING_JOB_NOT_FOUND}: 이 게시글의 작업이 아닐 때,
     *         {@code PARSING_JOB_NOT_FAILED}: 실패한 작업이 아닐 때
     */
    @Transactional
    public ParseJobResponse retry(Long postId, Long jobId) {
        postFileService.lockDraft(postId);
        ParseJob job = parseJobRepository.findByIdAndPostId(jobId, postId)
                .orElseThrow(() -> new ApplicationException(ParsingExceptionCode.PARSING_JOB_NOT_FOUND));
        job.retry();
        return ParseJobResponse.from(job);
    }

    /**
     * 파일과 그 추출 작업을 게시글에서 지운다.
     *
     * @return 저장소에서 지울 위치. 복제한 글이 같은 원본을 쓰고 있으면 비어 있다
     * @throws ApplicationException {@code POST_PARSING_IN_PROGRESS}: 이 파일의 추출이 끝나지 않았을 때. 나머지 오류는
     *         {@link PostFileService#lockDraftForRemove}, {@link PostFileService#remove}와 같다
     */
    @Transactional
    public Optional<String> removeFile(Long postId, Long fileId) {
        postFileService.lockDraftForRemove(postId);
        List<ParseJob> jobs = parseJobRepository.findByPostIdAndFileId(postId, fileId);
        if (jobs.stream().anyMatch(ParseJob::isInProgress)) {
            throw new ApplicationException(PostExceptionCode.POST_PARSING_IN_PROGRESS);
        }
        // 작업이 파일 행을 참조하므로 먼저 지운다
        parseJobRepository.deleteAll(jobs);
        parseJobRepository.flush();
        return postFileService.remove(postId, fileId);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteAll(Long postId) {
        parseJobRepository.deleteAllByPostId(postId);
    }

    @Override
    public boolean isInProgress(Long postId) {
        return parseJobRepository.existsByPostIdAndStateIn(postId,
                List.of(ParseJobState.PENDING, ParseJobState.RUNNING));
    }

    /** 가장 오래 기다린 작업을 진행 중으로 바꾼다. 부르는 스레드가 하나라 잠그지 않는다. */
    @Transactional
    public Optional<ParseTask> startNext() {
        return parseJobRepository.findFirstByStateOrderByIdAsc(ParseJobState.PENDING).map(job -> {
            job.start();
            return new ParseTask(job.getId(), job.getPostId(), job.getFileId(),
                    postFileService.getStored(job.getPostId(), job.getFileId()).storageKey());
        });
    }

    /** 초안 청크를 게시글에 붙이고 작업을 성공으로 끝낸다. 하나라도 실패하면 둘 다 남기지 않는다. */
    @Transactional
    public void succeed(ParseTask task, int pageCount, List<DraftChunk> drafts) {
        chunkService.appendDraft(task.postId(), task.fileId(), pageCount, drafts);
        parseJobRepository.findById(task.jobId()).orElseThrow().succeed();
    }

    /**
     * 진행 중인 작업을 실패로 끝낸다. 진행 중이 아니면 바꾸지 않는다. 성공은 저장됐는데 응답만 끊긴 작업을 실패로 덮으면
     * 재시도할 때 청크가 두 번 붙는다.
     */
    @Transactional
    public void fail(ParseTask task, String error) {
        parseJobRepository.findById(task.jobId())
                .filter(job -> job.getState() == ParseJobState.RUNNING)
                .ifPresent(job -> job.fail(error));
    }

    /**
     * 진행 중으로 남은 작업을 {@link ParseJob#recover}로 정리한다. 처리 중인 작업이 없을 때만 부른다. backend는 하나만
     * 실행한다.
     */
    @Transactional
    public void recoverInterrupted() {
        parseJobRepository.findByState(ParseJobState.RUNNING).forEach(ParseJob::recover);
    }

    /** 진행 중으로 바꾼 작업 하나. */
    public record ParseTask(Long jobId, Long postId, Long fileId, String storageKey) {
    }
}
