# MVP Release

Release version: `v0.1.0`

Release date: `2026-05-17`

## Release Readiness Checklist

- [x] Application starts cleanly with local PostgreSQL/pgvector.
- [x] Docker Compose starts PostgreSQL and Ollama on documented ports.
- [x] Web UI responds on `http://localhost:8088/`.
- [x] Repository scan works for a path under `REPO_ALLOWED_ROOT`.
- [x] Repository indexing stores chunks and local embeddings.
- [x] Incremental indexing skips unchanged files.
- [x] Keyword, semantic, and hybrid retrieval work.
- [x] Context pack generation returns deterministic Markdown.
- [x] Test suite passes.
- [x] Documentation covers setup, configuration, APIs, Web UI, testing, troubleshooting, and limitations.
- [x] MIT License and disclaimer documents are present and referenced.
- [x] No temporary smoke logs, generated archives, local database dumps, or secrets are tracked.

## Smoke Test Summary

Last verified flow:

1. Start Docker Compose.
2. Verify PostgreSQL health and pgvector extension.
3. Verify Ollama and `mxbai-embed-large`.
4. Start the Spring Boot app.
5. Open the Web UI.
6. Scan a local repository.
7. Index repository docs with embeddings.
8. Run hybrid retrieval.
9. Generate a Markdown context pack.
10. Repeat indexing and verify unchanged-file counters.

Observed results:

- PostgreSQL: healthy on `5533`
- pgvector: available
- Ollama: available on `5534`
- Embedding model: `mxbai-embed-large`
- Web UI: `200 OK`
- Retrieval: returned scoped hybrid results
- Context pack: generated Markdown without truncation
- Incremental indexing: unchanged files skipped without regenerating embeddings

## GitHub Release Notes Draft

Local RAG Assistant `v0.1.0` is the first MVP release.

Highlights:

- Local-only repository scanning and indexing.
- PostgreSQL 16 + pgvector chunk storage.
- Local Ollama embeddings with `mxbai-embed-large`.
- Keyword, semantic, and hybrid retrieval modes.
- Incremental indexing by content hash with stale cleanup.
- Deterministic Markdown context pack generation.
- Filesystem safety model with allowed-root enforcement, symlink skipping, blocked paths, ignored directories, and sensitive-file filtering.
- Simple Web UI and REST API for scan, index, retrieve, context pack, and embedding diagnostics.
- Docker Compose setup for PostgreSQL/pgvector and Ollama.
- Integration tests covering lifecycle, filesystem security, retrieval, context packs, embeddings, and PostgreSQL schema.
- MIT License with an explicit project disclaimer for local file indexing and context sharing risks.

## Post-MVP Roadmap

- Improve ranking and semantic reranking.
- Add smarter context compression and token budgeting.
- Improve multi-repository workflows.
- Add background indexing and progress persistence.
- Refine Web UI for larger repositories.
- Add richer file/language metadata.
- Improve observability for long indexing runs.

## Known MVP Limitations

- Local-only; no hosted repository integration.
- No auth or multi-user support.
- No Git branch/history awareness.
- No distributed indexing.
- Semantic and hybrid retrieval require local Ollama.
- Token estimation is approximate.
- Ranking is intentionally simple and deterministic.
