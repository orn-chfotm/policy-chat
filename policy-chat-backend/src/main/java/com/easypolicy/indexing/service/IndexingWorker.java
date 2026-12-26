package com.easypolicy.indexing.service;

import com.easypolicy.ai.port.EmbeddingException;
import com.easypolicy.ai.port.EmbeddingPort;
import com.easypolicy.board.service.BoardService;
import com.easypolicy.indexing.dto.ClaimedJob;
import com.easypolicy.indexing.dto.CleanupTarget;
import com.easypolicy.post.dto.ChunkResponse;
import com.easypolicy.post.dto.ChunkTreeResponse;
import com.easypolicy.post.service.ChunkService;
import com.easypolicy.search.port.ChunkDocument;
import com.easypolicy.search.port.SearchException;
import com.easypolicy.search.port.SearchPort;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 색인 작업을 하나씩 처리하고, 할 일이 없으면 정리 대상을 지운다.
 *
 * <p>트랜잭션을 열지 않는다. DB는 service의 짧은 트랜잭션으로만 쓰고, 임베딩과 ES는 그 밖에서 부른다. 소유권을 잃거나
 * 스레드가 interrupt되면 아무것도 기록하지 않고 그만둔다. interrupt된 작업은 lease가 지난 뒤 다시 가져간다.
 */
@Component
@EnableConfigurationProperties(IndexingProperties.class)
@RequiredArgsConstructor
public class IndexingWorker {

    private static final Logger log = LoggerFactory.getLogger(IndexingWorker.class);

    private static final double MIN_VECTOR_SCORE = 0.99;
    private static final int KEYWORD_LENGTH = 100;
    private static final int REPORTED_TITLES = 5;
    private static final int TITLE_LENGTH = 50;
    private static final int LOGGED_FRAMES = 15;

    private static final String PROFILE_CHANGED =
            "임베딩 모델 정보가 발행을 요청할 때와 다릅니다. 모델 설정을 확인한 뒤 다시 발행해주세요.";
    private static final String UNEXPECTED = "발행 중 오류가 발생했습니다. 다시 시도해주세요.";

    private final IndexingExecutionService executionService;
    private final EmbeddingPort embeddingPort;
    private final SearchPort searchPort;
    private final BoardService boardService;
    private final ChunkService chunkService;
    private final IndexingProperties properties;

    private final String owner = "indexing-worker-" + UUID.randomUUID();
    /** 처리 중인 작업. heartbeat 스레드가 함께 본다. */
    private final AtomicReference<Run> current = new AtomicReference<>();

    /** 가져올 수 있는 작업을 모두 처리한 뒤 때가 된 정리 대상을 지운다. */
    public void runPending() {
        while (!Thread.currentThread().isInterrupted()) {
            var job = executionService.claim(owner);
            if (job.isEmpty()) {
                cleanUp();
                return;
            }
            process(new Run(job.get()));
        }
    }

    /** 처리 중인 작업의 lease를 늘린다. 처리 중인 작업이 없으면 아무것도 하지 않는다. */
    public void heartbeat() {
        Run run = current.get();
        if (run != null && !executionService.heartbeat(run.job)) {
            run.lost = true;
        }
    }

    private void process(Run run) {
        current.set(run);
        try {
            index(run);
        } catch (Stopped e) {
            log.info("indexing job stopped: jobId={}", run.job.jobId());
        } catch (RuntimeException | Error e) {
            // 소유권을 잃었거나 서버가 종료 중이면 실패로 남기지 않는다
            if (!run.lost && !interrupted(e)) {
                fail(run.job, e);
            }
        } finally {
            current.set(null);
        }
    }

    private void index(Run run) {
        ClaimedJob job = run.job;
        requireSameProfile(run);

        // 긴 청크부터 처리한다. 맨 앞의 것이 검증에 쓰는 대표 청크다
        List<PreparedChunk> chunks = loadChunks(job);
        List<String> overLimit = new ArrayList<>();
        float[] representativeVector = null;
        int processed = 0;
        int batchSize = properties.embeddingBatchSize();
        for (int from = 0; from < chunks.size(); from += batchSize) {
            List<PreparedChunk> batch = chunks.subList(from, Math.min(from + batchSize, chunks.size()));
            int found = overLimit.size();
            List<float[]> vectors = embed(run, batch, overLimit);
            if (overLimit.isEmpty()) {
                List<ChunkDocument> documents = new ArrayList<>(batch.size());
                for (int i = 0; i < batch.size(); i++) {
                    documents.add(withEmbedding(batch.get(i).document(), vectors.get(i)));
                }
                retrying(run, () -> searchPort.index(documents));
                if (representativeVector == null) {
                    representativeVector = vectors.getFirst();
                }
                processed += documents.size();
                require(executionService.saveProgress(job, processed));
            } else if (overLimit.size() == found) {
                // 한도를 넘는 청크가 없는 묶음을 만나면 더 찾지 않는다
                break;
            }
        }
        if (!overLimit.isEmpty()) {
            throw new IndexingFailure(tooLong(overLimit));
        }

        require(executionService.startVerifying(job));
        verify(run, chunks.stream().map(PreparedChunk::document).toList(), representativeVector);
        requireActive(run);
        require(executionService.complete(job));
    }

    private void requireSameProfile(Run run) {
        String profile = run.job.modelProfile();
        if (!profile.equals(embeddingPort.modelProfile())
                || !profile.equals(retrying(run, embeddingPort::fetchModelProfile, e -> true))) {
            throw new IndexingFailure(PROFILE_CHANGED);
        }
        retrying(run, () -> searchPort.ensureIndex(profile));
    }

    /** 본문이 있는 청크를 임베딩 전의 문서로 만든다. 본문이 긴 순서이고 길이가 같으면 id 순서다. */
    private List<PreparedChunk> loadChunks(ClaimedJob job) {
        String boardName = boardService.get(job.boardId()).name();
        ChunkTreeResponse tree = chunkService.get(job.postId());
        Map<Long, ChunkResponse> chunkById = tree.chunks().stream()
                .collect(Collectors.toMap(ChunkResponse::id, Function.identity()));
        return tree.chunks().stream()
                .filter(chunk -> !chunk.content().isBlank())
                .sorted(Comparator.comparingInt((ChunkResponse chunk) -> chunk.content().length()).reversed()
                        .thenComparing(ChunkResponse::id))
                .map(chunk -> {
                    LinkedList<String> categoryPath = new LinkedList<>();
                    for (Long id = chunk.parentId(); id != null; id = chunkById.get(id).parentId()) {
                        categoryPath.addFirst(chunkById.get(id).title());
                    }
                    List<String> breadcrumb = new ArrayList<>(categoryPath);
                    breadcrumb.addFirst(boardName);
                    // 상위 분류가 없으면 카테고리 줄을 뺀다
                    String category = categoryPath.isEmpty()
                            ? "" : "카테고리: " + String.join(" > ", categoryPath) + "\n";
                    String input = "게시판: " + boardName + "\n" + category + "제목: " + chunk.title()
                            + "\n본문: " + chunk.content();
                    ChunkDocument document = new ChunkDocument(job.boardId(), job.postId(), chunk.id(),
                            chunk.parentId(), chunk.type().name(), categoryPath, chunk.title(), chunk.content(),
                            String.join(" > ", breadcrumb), chunk.clauseNo(),
                            chunk.sources().stream()
                                    .filter(source -> source.fileId() != null)
                                    .map(source -> source.fileId())
                                    .distinct()
                                    .toList(),
                            chunk.sources().stream()
                                    .map(source -> new ChunkDocument.SourceAnchor(source.sourceKind().name(),
                                            source.fileId(), source.pageStart(), source.pageEnd()))
                                    .toList(),
                            tree.relations().stream()
                                    .filter(relation -> relation.sourceChunkId().equals(chunk.id()))
                                    .map(relation -> new ChunkDocument.Relation(relation.targetChunkId(),
                                            relation.relationType().name()))
                                    .toList(),
                            chunk.effectiveFrom(), chunk.effectiveTo(), null);
                    return new PreparedChunk(input, document);
                })
                .toList();
    }

    /**
     * 묶음을 임베딩한다. 시간 초과나 한도 초과면 하나씩 다시 보낸다. 한도를 넘은 청크의 제목은 {@code overLimit}에
     * 더하며, 그때 돌려주는 벡터는 청크와 짝이 맞지 않으므로 쓰지 않는다.
     */
    private List<float[]> embed(Run run, List<PreparedChunk> batch, List<String> overLimit) {
        List<String> inputs = batch.stream().map(PreparedChunk::input).toList();
        try {
            // 여러 개를 보내 시간이 초과되면 같은 묶음을 다시 보내지 않고 나눈다
            return retrying(run, () -> embeddingPort.embed(inputs), e -> inputs.size() == 1
                    || !(e instanceof EmbeddingException failure
                            && failure.getReason() == EmbeddingException.Reason.TIMEOUT));
        } catch (EmbeddingException e) {
            boolean tooLong = e.getReason() == EmbeddingException.Reason.INPUT_TOO_LONG;
            if (batch.size() > 1 && (tooLong || e.getReason() == EmbeddingException.Reason.TIMEOUT)) {
                List<float[]> vectors = new ArrayList<>(batch.size());
                for (PreparedChunk chunk : batch) {
                    vectors.addAll(embed(run, List.of(chunk), overLimit));
                }
                return vectors;
            }
            if (tooLong) {
                overLimit.add(batch.getFirst().document().title());
                return List.of();
            }
            throw e;
        }
    }

    private void verify(Run run, List<ChunkDocument> chunks, float[] representativeVector) {
        Long postId = run.job.postId();
        retrying(run, searchPort::refresh);
        Set<String> expected = chunks.stream().map(ChunkDocument::documentId).collect(Collectors.toSet());
        check(expected.equals(retrying(run, () -> searchPort.findDocumentIds(postId), e -> true)), "문서 목록");
        check(retrying(run, () -> searchPort.countEmbedded(postId), e -> true) == expected.size(), "벡터 수");
        String content = chunks.getFirst().content();
        String keyword = content.codePointCount(0, content.length()) <= KEYWORD_LENGTH
                ? content : content.substring(0, content.offsetByCodePoints(0, KEYWORD_LENGTH));
        check(retrying(run, () -> searchPort.countByContent(postId, keyword), e -> true) > 0, "키워드 검색");
        OptionalDouble score =
                retrying(run, () -> searchPort.findTopVectorScore(postId, representativeVector), e -> true);
        check(score.isPresent() && score.getAsDouble() >= MIN_VECTOR_SCORE, "벡터 검색");
    }

    private void retrying(Run run, Runnable call) {
        retrying(run, () -> {
            call.run();
            return null;
        }, e -> true);
    }

    /**
     * 외부 호출을 한다. 일시 오류이고 {@code retryable}이면 간격을 두 배씩 늘려 가며 다시 부른다. 소유권을 잃었거나
     * interrupt됐으면 부르지 않는다.
     */
    private <T> T retrying(Run run, Supplier<T> call, Predicate<RuntimeException> retryable) {
        long delay = properties.retryDelay().toMillis();
        for (int retry = 0; ; retry++) {
            requireActive(run);
            try {
                return call.get();
            } catch (EmbeddingException | SearchException e) {
                if (interrupted(e)) {
                    throw new Stopped();
                }
                if (retry >= properties.externalRetries() || !isTransient(e) || !retryable.test(e)) {
                    throw e;
                }
            }
            try {
                Thread.sleep(delay << retry);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new Stopped();
            }
        }
    }

    private static boolean isTransient(RuntimeException error) {
        if (error instanceof EmbeddingException embedding) {
            return embedding.getReason() == EmbeddingException.Reason.UNAVAILABLE
                    || embedding.getReason() == EmbeddingException.Reason.TIMEOUT;
        }
        return error instanceof SearchException search && search.getReason() == SearchException.Reason.UNAVAILABLE;
    }

    /** 클라이언트가 interrupt 표시를 지우고 원인으로만 남긴 경우에는 표시를 되살린다. */
    private static boolean interrupted(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
        }
        return Thread.currentThread().isInterrupted();
    }

    private static void requireActive(Run run) {
        if (run.lost || Thread.currentThread().isInterrupted()) {
            throw new Stopped();
        }
    }

    /** 소유권이 필요한 보고가 거부됐으면 그만둔다. */
    private static void require(boolean owned) {
        if (!owned) {
            throw new Stopped();
        }
    }

    private static void check(boolean passed, String item) {
        if (!passed) {
            throw new IndexingFailure("색인 결과 검증에 실패했습니다(" + item + "). 다시 시도해주세요.");
        }
    }

    private void fail(ClaimedJob job, Throwable error) {
        String message = switch (error) {
            case IndexingFailure failure -> {
                log.warn("indexing job failed: jobId={}", job.jobId());
                yield failure.getMessage();
            }
            case EmbeddingException failure -> {
                log.warn("indexing job failed: jobId={}, embedding={}", job.jobId(), failure.getReason());
                yield switch (failure.getReason()) {
                    case UNAVAILABLE, TIMEOUT -> "임베딩 서버가 응답하지 않아 발행에 실패했습니다. 잠시 뒤 다시 시도해주세요.";
                    case INVALID, INPUT_TOO_LONG -> "임베딩 모델이 요청을 처리하지 못했습니다. 모델 설정을 확인해주세요.";
                };
            }
            case SearchException failure -> {
                log.warn("indexing job failed: jobId={}, search={}", job.jobId(), failure.getReason());
                yield switch (failure.getReason()) {
                    case UNAVAILABLE -> "검색 서버가 응답하지 않아 발행에 실패했습니다. 잠시 뒤 다시 시도해주세요.";
                    case REJECTED -> "검색 서버가 색인 요청을 거절해 발행에 실패했습니다.";
                    case PROFILE_MISMATCH -> "검색 인덱스를 만든 임베딩 모델이 현재 설정과 다릅니다. 모델 설정을 확인해주세요.";
                };
            }
            default -> {
                logUnexpected("indexing job failed", job.jobId(), error);
                yield UNEXPECTED;
            }
        };
        try {
            executionService.fail(job, message);
        } catch (RuntimeException e) {
            // 남기지 못하면 lease가 지난 뒤 다시 가져간다
            logUnexpected("indexing failure not saved", job.jobId(), e);
        }
    }

    /** message와 예외 객체에는 본문이 섞일 수 있어 종류와 위치만 남긴다. */
    private static void logUnexpected(String event, Long id, Throwable error) {
        log.error("{}: id={}, exception={}, at={}", event, id, error.getClass().getName(),
                Arrays.stream(error.getStackTrace()).limit(LOGGED_FRAMES).toList());
    }

    private static String tooLong(List<String> titles) {
        String listed = titles.stream()
                .limit(REPORTED_TITLES)
                .map(title -> title.codePointCount(0, title.length()) <= TITLE_LENGTH
                        ? title : title.substring(0, title.offsetByCodePoints(0, TITLE_LENGTH)))
                .collect(Collectors.joining(", "));
        String rest = titles.size() > REPORTED_TITLES ? " 외 " + (titles.size() - REPORTED_TITLES) + "개" : "";
        return "임베딩 모델의 입력 한도를 넘는 청크가 있습니다: " + listed + rest
                + ". 글을 복제해 청크를 나눈 뒤 다시 승인하고 발행해주세요.";
    }

    /** 처리 중인 작업이 없을 때만 부른다. 한 대상이 실패해도 다음 대상을 계속한다. */
    private void cleanUp() {
        for (CleanupTarget target : executionService.findDueCleanups()) {
            if (Thread.currentThread().isInterrupted()) {
                return;
            }
            try {
                if (executionService.prepareCleanup(target)) {
                    searchPort.deletePost(target.boardId(), target.postId());
                    executionService.finishCleanup(target);
                }
            } catch (RuntimeException | Error e) {
                if (interrupted(e)) {
                    return;
                }
                logUnexpected("index cleanup failed, postId", target.postId(), e);
                executionService.postponeCleanup(target);
            }
        }
    }

    private static ChunkDocument withEmbedding(ChunkDocument d, float[] embedding) {
        return new ChunkDocument(d.boardId(), d.postId(), d.chunkId(), d.parentId(), d.type(), d.categoryPath(),
                d.title(), d.content(), d.breadcrumbText(), d.clauseNo(), d.fileId(), d.sourceAnchor(),
                d.relations(), d.effectiveFrom(), d.effectiveTo(), embedding);
    }

    /** 색인할 청크 하나. {@code input}은 임베딩 입력이고 {@code document}에는 아직 벡터가 없다. */
    private record PreparedChunk(String input, ChunkDocument document) {
    }

    /** 처리 중인 작업과 소유권 상실 여부. */
    private static final class Run {
        private final ClaimedJob job;
        private volatile boolean lost;

        private Run(ClaimedJob job) {
            this.job = job;
        }
    }

    /** 실패를 기록하지 않고 작업을 그만둔다. */
    private static final class Stopped extends RuntimeException {
    }

    /** 관리자에게 보여줄 원인을 가진 실패. */
    private static final class IndexingFailure extends RuntimeException {
        private IndexingFailure(String message) {
            super(message);
        }
    }
}
