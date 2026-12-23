# 운영·복구

> 근거: 기술서 v6.0 §26, §28

## 1. 운영·복구

- Actuator/Prometheus로 Job·ES 상태, 지연, GPU 메트릭을 관측한다. ES·PG I/O, GPU VRAM, 큐 길이, p95를 모니터링한다.
- PostgreSQL + 원본 파일을 백업한다. ES는 snapshot을 쓰거나 현재 활성 게시글 전체를 재구축한다.
- 복원 검증을 정기적으로 한다.
