package com.easypolicy.post.service;

import com.easypolicy.global.error.exception.ApplicationException;
import com.easypolicy.post.code.PostExceptionCode;
import com.easypolicy.post.domain.ChunkRelation;
import com.easypolicy.post.domain.ChunkType;
import com.easypolicy.post.domain.Post;
import com.easypolicy.post.domain.PostChunk;
import com.easypolicy.post.domain.PostChunkSource;
import com.easypolicy.post.dto.ChunkNodeRequest;
import com.easypolicy.post.dto.ChunkRelationRequest;
import com.easypolicy.post.dto.ChunkRelationResponse;
import com.easypolicy.post.dto.ChunkResponse;
import com.easypolicy.post.dto.ChunkSourceRequest;
import com.easypolicy.post.dto.ChunkSourceResponse;
import com.easypolicy.post.dto.ChunkTreeResponse;
import com.easypolicy.post.dto.ChunkTreeUpdateRequest;
import com.easypolicy.post.dto.DraftChunk;
import com.easypolicy.post.dto.PostFileResponse;
import com.easypolicy.post.repository.ChunkRelationRepository;
import com.easypolicy.post.repository.PostChunkRepository;
import com.easypolicy.post.repository.PostChunkSourceRepository;
import com.easypolicy.post.repository.PostRepository;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class ChunkService {

    private final PostRepository postRepository;
    private final PostChunkRepository postChunkRepository;
    private final PostChunkSourceRepository postChunkSourceRepository;
    private final ChunkRelationRepository chunkRelationRepository;
    private final PostFileService postFileService;

    /**
     * 게시글의 청크 트리를 조회한다. 부모 다음에 그 자식이 순서대로 온다.
     *
     * @throws ApplicationException {@code POST_NOT_FOUND}: 게시글이 없을 때
     */
    public ChunkTreeResponse get(Long postId) {
        return toResponse(postRepository.findById(postId)
                .orElseThrow(() -> new ApplicationException(PostExceptionCode.POST_NOT_FOUND)));
    }

    /** 게시글의 출처, 연관, 청크를 이 순서로 지운다. 게시글 삭제 트랜잭션에서만 쓴다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteAll(Long postId) {
        postChunkSourceRepository.deleteAllByPostId(postId);
        chunkRelationRepository.deleteAllByPostId(postId);
        postChunkRepository.deleteAllByPostId(postId);
    }

    /** 본문이 비어 있지 않은 청크 수를 센다. 유형은 따지지 않는다. 색인할 청크의 수다. */
    public int countWithContent(Long postId) {
        return (int) postChunkRepository.findByPostIdOrderBySortOrderAscIdAsc(postId).stream()
                .filter(chunk -> !chunk.getContent().isBlank())
                .count();
    }

    /**
     * 청크 트리와 연관 연결을 요청 내용으로 바꾼다. 요청에 없는 기존 청크와 연결은 삭제한다.
     *
     * @throws ApplicationException {@code POST_UPDATE_FAILED}: 수정할 게시글이 없을 때,
     *         {@code POST_NOT_DRAFT}: 작성 중인 글이 아닐 때,
     *         {@code POST_EDIT_CONFLICT}: 편집을 시작한 뒤에 글이 바뀌었을 때,
     *         {@code CHUNK_INVALID_TREE}: key가 겹치거나 부모가 없거나 순환할 때,
     *         {@code CHUNK_NOT_IN_POST}: 다른 글의 청크이거나 같은 청크가 두 번 있을 때,
     *         {@code CHUNK_INVALID_RELATION}: 자기 자신이나 없는 청크를 잇거나 같은 연결이 두 번 있을 때,
     *         {@code CHUNK_INVALID_SOURCE}: 다른 글의 파일이거나 파일에 없는 페이지일 때
     */
    @Transactional
    public ChunkTreeResponse update(Long postId, ChunkTreeUpdateRequest request) {
        Post post = lock(postId, PostExceptionCode.POST_UPDATE_FAILED);
        post.requireDraft();
        post.requireUnchangedSince(request.updatedAt());
        requireTree(request.chunks());
        requireSources(postId, request.chunks());
        requireRelations(request);

        // 같은 연결을 다시 넣을 때 UNIQUE에 걸리지 않게 삭제를 먼저 반영한다
        postChunkSourceRepository.deleteAll(postChunkSourceRepository.findByPostIdOrderByIdAsc(postId));
        chunkRelationRepository.deleteAll(chunkRelationRepository.findByPostIdOrderByIdAsc(postId));
        chunkRelationRepository.flush();

        Map<String, PostChunk> chunkByKey = saveChunks(postId, request.chunks());
        List<PostChunkSource> sources = new ArrayList<>();
        for (ChunkNodeRequest node : request.chunks()) {
            Long chunkId = chunkByKey.get(node.key()).getId();
            if (node.sources().isEmpty()) {
                sources.add(PostChunkSource.manual(postId, chunkId));
            }
            node.sources().forEach(source -> sources.add(PostChunkSource.pdf(
                    postId, chunkId, source.fileId(), source.pageStart(), source.pageEnd())));
        }
        postChunkSourceRepository.saveAll(sources);
        chunkRelationRepository.saveAll(request.relations().stream()
                .map(relation -> ChunkRelation.of(postId, chunkByKey.get(relation.sourceKey()).getId(),
                        chunkByKey.get(relation.targetKey()).getId(), relation.relationType()))
                .toList());
        return toResponse(touch(post));
    }

    /**
     * 파일에서 만든 초안 청크를 기존 청크 뒤에 붙이고 파일의 페이지 수를 기록한다.
     *
     * @throws ApplicationException {@code POST_NOT_FOUND}: 게시글이 없을 때,
     *         {@code POST_NOT_DRAFT}: 작성 중인 글이 아닐 때,
     *         {@code POST_FILE_NOT_FOUND}: 이 게시글의 파일이 아닐 때
     */
    @Transactional
    public void appendDraft(Long postId, Long fileId, int pageCount, List<DraftChunk> drafts) {
        Post post = lock(postId);
        post.requireDraft();
        postFileService.markParsed(postId, fileId, pageCount);

        Map<Long, Integer> nextOrder = new HashMap<>();
        nextOrder.put(null, postChunkRepository.findByPostIdOrderBySortOrderAscIdAsc(postId).stream()
                .filter(chunk -> chunk.getParentId() == null)
                .mapToInt(chunk -> chunk.getSortOrder() + 1)
                .max().orElse(0));
        Map<String, Long> idByKey = new HashMap<>();
        for (DraftChunk draft : drafts) {
            PostChunk chunk = PostChunk.create(postId, draft.content());
            Long parentId = draft.parentKey() == null ? null : idByKey.get(draft.parentKey());
            chunk.moveTo(parentId, takeOrder(nextOrder, parentId));
            Long chunkId = postChunkRepository.save(chunk).getId();
            idByKey.put(draft.key(), chunkId);
            postChunkSourceRepository.save(
                    PostChunkSource.pdf(postId, chunkId, fileId, draft.pageStart(), draft.pageEnd()));
        }
        touch(post);
    }

    /** 새 글로 청크·출처·연관을 복제하고 새 청크 id를 반환한다. */
    @Transactional
    List<Long> copyAll(Long postId, Long newPostId, Map<Long, Long> fileIds) {
        List<PostChunk> originals = postChunkRepository.findByPostIdOrderBySortOrderAscIdAsc(postId);
        Map<Long, PostChunk> copyByOriginalId = new HashMap<>();
        for (PostChunk original : originals) {
            copyByOriginalId.put(original.getId(),
                    postChunkRepository.save(PostChunk.create(newPostId, original.toContent())));
        }
        for (PostChunk original : originals) {
            Long parentId = original.getParentId() == null
                    ? null : copyByOriginalId.get(original.getParentId()).getId();
            copyByOriginalId.get(original.getId()).moveTo(parentId, original.getSortOrder());
        }
        postChunkSourceRepository.saveAll(postChunkSourceRepository.findByPostIdOrderByIdAsc(postId).stream()
                .map(source -> source.copyTo(newPostId, copyByOriginalId.get(source.getChunkId()).getId(),
                        source.getFileId() == null ? null : fileIds.get(source.getFileId())))
                .toList());
        chunkRelationRepository.saveAll(chunkRelationRepository.findByPostIdOrderByIdAsc(postId).stream()
                .map(relation -> ChunkRelation.of(newPostId,
                        copyByOriginalId.get(relation.getSourceChunkId()).getId(),
                        copyByOriginalId.get(relation.getTargetChunkId()).getId(), relation.getRelationType()))
                .toList());
        return originals.stream().map(original -> copyByOriginalId.get(original.getId()).getId()).toList();
    }

    void requireComplete(Long postId) {
        List<PostChunk> contents = postChunkRepository.findByPostIdOrderBySortOrderAscIdAsc(postId).stream()
                .filter(chunk -> chunk.getType() != ChunkType.GROUP)
                .toList();
        if (contents.isEmpty() || contents.stream().anyMatch(chunk -> chunk.getContent().isBlank())) {
            throw new ApplicationException(PostExceptionCode.POST_CONTENT_INCOMPLETE);
        }
    }

    private Post lock(Long postId) {
        return lock(postId, PostExceptionCode.POST_NOT_FOUND);
    }

    private Post lock(Long postId, PostExceptionCode notFound) {
        return postRepository.findWithLockById(postId)
                .orElseThrow(() -> new ApplicationException(notFound));
    }

    private Post touch(Post post) {
        post.changeContent();
        return postRepository.saveAndFlush(post);
    }

    private Map<String, PostChunk> saveChunks(Long postId, List<ChunkNodeRequest> nodes) {
        Map<Long, PostChunk> existing = postChunkRepository.findByPostIdOrderBySortOrderAscIdAsc(postId).stream()
                .collect(Collectors.toMap(PostChunk::getId, Function.identity()));
        Map<String, PostChunk> chunkByKey = new HashMap<>();
        for (ChunkNodeRequest node : nodes) {
            PostChunk chunk;
            if (node.id() == null) {
                chunk = postChunkRepository.save(PostChunk.create(postId, node.toUpdate()));
            } else {
                chunk = existing.remove(node.id());
                if (chunk == null) {
                    throw new ApplicationException(PostExceptionCode.CHUNK_NOT_IN_POST);
                }
                chunk.update(node.toUpdate());
            }
            chunkByKey.put(node.key(), chunk);
        }
        Map<Long, Integer> nextOrder = new HashMap<>();
        for (ChunkNodeRequest node : nodes) {
            Long parentId = node.parentKey() == null ? null : chunkByKey.get(node.parentKey()).getId();
            chunkByKey.get(node.key()).moveTo(parentId, takeOrder(nextOrder, parentId));
        }
        postChunkRepository.deleteAll(existing.values());
        return chunkByKey;
    }

    private static int takeOrder(Map<Long, Integer> nextOrder, Long parentId) {
        int order = nextOrder.getOrDefault(parentId, 0);
        nextOrder.put(parentId, order + 1);
        return order;
    }

    private static void requireTree(List<ChunkNodeRequest> nodes) {
        Map<String, String> parentByKey = new HashMap<>();
        for (ChunkNodeRequest node : nodes) {
            if (parentByKey.containsKey(node.key())) {
                throw new ApplicationException(PostExceptionCode.CHUNK_INVALID_TREE);
            }
            parentByKey.put(node.key(), node.parentKey());
        }
        Set<String> safe = new HashSet<>();
        for (String key : parentByKey.keySet()) {
            Set<String> path = new HashSet<>();
            for (String current = key; current != null && !safe.contains(current); current = parentByKey.get(current)) {
                if (!parentByKey.containsKey(current) || !path.add(current)) {
                    throw new ApplicationException(PostExceptionCode.CHUNK_INVALID_TREE);
                }
            }
            safe.addAll(path);
        }
    }

    private void requireSources(Long postId, List<ChunkNodeRequest> nodes) {
        Map<Long, PostFileResponse> files = postFileService.getAll(postId).stream()
                .collect(Collectors.toMap(PostFileResponse::id, Function.identity()));
        for (ChunkNodeRequest node : nodes) {
            for (ChunkSourceRequest source : node.sources()) {
                PostFileResponse file = files.get(source.fileId());
                if (file == null || file.pageCount() == null || source.pageEnd() > file.pageCount()) {
                    throw new ApplicationException(PostExceptionCode.CHUNK_INVALID_SOURCE);
                }
            }
        }
    }

    private static void requireRelations(ChunkTreeUpdateRequest request) {
        Set<String> keys = request.chunks().stream().map(ChunkNodeRequest::key).collect(Collectors.toSet());
        Set<ChunkRelationRequest> seen = new HashSet<>();
        for (ChunkRelationRequest relation : request.relations()) {
            if (!keys.contains(relation.sourceKey()) || !keys.contains(relation.targetKey())
                    || relation.sourceKey().equals(relation.targetKey()) || !seen.add(relation)) {
                throw new ApplicationException(PostExceptionCode.CHUNK_INVALID_RELATION);
            }
        }
    }

    private ChunkTreeResponse toResponse(Post post) {
        Map<Long, List<ChunkSourceResponse>> sources =
                postChunkSourceRepository.findByPostIdOrderByIdAsc(post.getId()).stream()
                        .collect(Collectors.groupingBy(PostChunkSource::getChunkId,
                                Collectors.mapping(ChunkSourceResponse::from, Collectors.toList())));
        List<PostChunk> chunks = postChunkRepository.findByPostIdOrderBySortOrderAscIdAsc(post.getId());
        List<ChunkResponse> ordered = new ArrayList<>();
        addChildren(null, chunks, sources, ordered);
        return new ChunkTreeResponse(post.getUpdatedAt(), ordered,
                chunkRelationRepository.findByPostIdOrderByIdAsc(post.getId()).stream()
                        .map(ChunkRelationResponse::from).toList());
    }

    private static void addChildren(Long parentId, List<PostChunk> chunks,
            Map<Long, List<ChunkSourceResponse>> sources, List<ChunkResponse> ordered) {
        for (PostChunk chunk : chunks) {
            if (Objects.equals(chunk.getParentId(), parentId)) {
                ordered.add(ChunkResponse.of(chunk, sources.getOrDefault(chunk.getId(), List.of())));
                addChildren(chunk.getId(), chunks, sources, ordered);
            }
        }
    }
}
