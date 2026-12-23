---
paths:
  - "src/main/java/**/{repository,service,domain}/**/*.java"
  - "src/main/resources/db/migration/**"
---

# Entity 규칙

상태를 바꾸는 경로를 제한한다.

## 핵심 규칙
1. public setter를 두지 않는다. 기본 생성자는 `@NoArgsConstructor(access = AccessLevel.PROTECTED)`로 만든다.
2. 생성은 정적 팩토리로 한다. 빈 객체를 만든 뒤 값을 채우지 않는다.
3. 수정은 의도가 드러나는 메서드로 한다. Entity는 DTO를 모른다. 저장은 dirty checking에 맡긴다.
4. 컬렉션 getter는 수정할 수 없는 뷰를 반환한다.
5. 연관관계는 `LAZY`를 명시한다(`@ManyToOne`의 기본값은 EAGER다).
6. 상태 전이와 동결 규칙은 Entity 메서드 안에서 검사한다.

## 예시

```java
@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Post extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long boardId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PostStatus status;

    private Instant approvedAt;

    private Post(Long boardId, String title) {
        this.boardId = boardId;
        this.title = title;
        this.status = PostStatus.DRAFT;
    }

    public static Post draft(Long boardId, String title) {
        return new Post(boardId, title);
    }

    /** 내용을 동결한다. DRAFT가 아니면 승인할 수 없다. */
    public void approve(Instant now) {
        if (status != PostStatus.DRAFT) {
            throw new ApplicationException(PostExceptionCode.POST_NOT_DRAFT);
        }
        this.status = PostStatus.APPROVED;
        this.approvedAt = now;
    }
}
```

❌ `post.setStatus(PostStatus.APPROVED)`: 어디서든 상태를 바꿀 수 있어 동결 규칙을 지킬 수 없다.

상태 전이는 [데이터 모델](../../../../docs/project/database/postgresql/01-data-model.md) 2절을 따른다.
