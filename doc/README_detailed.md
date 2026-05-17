# Local RAG Assistant

Local RAG Assistant indexes a local filesystem repository and generates compact Markdown context packs for LLM. It is built for local developer workflows where the LLM should receive precise repository context without getting direct access to the repository.

RAG is used here as context preparation. It does not replace the LLM; it scans, filters, chunks, embeds, retrieves, and renders the smallest useful context for a user query.

## MVP Scope

Release version: `v0.1.0`

The MVP supports:

- local repository scanning with profile-based file filtering
- incremental repository indexing by content hash
- PostgreSQL 16 storage with pgvector embeddings
- local Ollama embeddings with `mxbai-embed-large`
- keyword, semantic, and hybrid retrieval
- deterministic Markdown context pack generation
- a simple Thymeleaf Web UI
- REST APIs and a Postman collection
- filesystem safety checks for local-only use
- integration tests, including PostgreSQL + pgvector Testcontainers coverage

The application never modifies the indexed repository.

## Quick Start

Prerequisites:

- Java 21
- Maven
- Docker with Docker Compose

Expected local ports:

- Web app: `8088`
- PostgreSQL: `5533`
- Ollama: `5534`

1. Clone the repository.

```bash
git clone <repository-url>
cd localrag
```

2. Configure the allowed repository root.

Set `REPO_ALLOWED_ROOT` to the parent directory that contains repositories you want to index. Keep it narrow.

```bash
REPO_ALLOWED_ROOT=/path/to/repos
```

On Windows PowerShell:

```powershell
$env:REPO_ALLOWED_ROOT = "D:\path\to\repos"
```

3. Start PostgreSQL/pgvector and Ollama.

```bash
docker compose up -d
```

The Ollama container serves on `http://localhost:5534` and pulls `mxbai-embed-large` if it is missing.

4. Start the application.

```bash
mvn spring-boot:run
```

5. Open the Web UI.

```text
http://localhost:8088/
```

6. Run the local workflow.

In the UI:

1. Enter a repository path under `REPO_ALLOWED_ROOT`.
2. Select a profile: `all`, `backend`, `frontend`, `docs`, or `tests`.
3. Scan the repository.
4. Index the repository.
5. Enter a retrieval query.
6. Choose `keyword`, `semantic`, or `hybrid`.
7. Retrieve chunks.
8. Generate and copy or download `context-pack.md`.

## Local-Only Philosophy

Local RAG Assistant is intentionally local:

- it accepts local filesystem paths only
- it stores data in local PostgreSQL
- it uses local Ollama embeddings
- it does not use GitHub APIs, cloud embeddings, tokens, or remote repository access
- it reads indexed repositories in read-only mode

The intended use is preparing a compact context pack that a developer can provide to an LLM explicitly.

## Architecture

Indexing pipeline:

```text
Local Repository
  -> RepositoryPathResolver
  -> RepositoryScanner
  -> RepositoryFileFilter
  -> ChunkingService
  -> IndexingService
  -> Ollama embeddings
  -> PostgreSQL documents/chunks + pgvector
```

Retrieval pipeline:

```text
Query
  -> RetrievalService
  -> keyword, semantic, or hybrid search
  -> scoped ranked chunks
  -> ContextPackService
  -> deterministic Markdown
```

Main components:

- `RepositoryScanner` walks the repository without following symlinks.
- `RepositoryFileFilter` applies ignored directories, file types, sensitive-file rules, file-size limits, and scan profiles.
- `ChunkingService` splits accepted text into deterministic chunks with line metadata.
- `IndexingService` stores documents/chunks and writes embeddings when enabled.
- `RetrievalService` performs keyword, semantic, or hybrid retrieval.
- `ContextPackService` deduplicates, budgets, groups, and renders Markdown context.
- REST controllers keep HTTP handling thin and delegate business logic to services.

### pgvector Usage

Flyway migrations create the schema and the pgvector `vector(1024)` embedding column. Chunk embeddings are stored in PostgreSQL and semantic retrieval uses pgvector cosine distance (`<=>`). The default Docker Compose database image is `pgvector/pgvector:pg16`.

### Embedding Flow

When `EMBEDDING_ENABLED=true`, indexing sends each stored chunk to Ollama at `OLLAMA_BASE_URL` using `OLLAMA_EMBEDDING_MODEL`. The vector is validated against `EMBEDDING_DIMENSIONS` before it is written to pgvector.

Semantic and hybrid retrieval embed the query with the same local model. Keyword retrieval does not require embeddings.

### Repository Synchronization Flow

`POST /api/index-repo` synchronizes one repository/profile scope:

- scans accepted files under the resolved repository root
- creates documents for new files
- reindexes changed files when the content hash changes
- skips unchanged files while updating `last_seen_at`
- removes database documents for deleted files in the same repository/profile scope
- preserves the last valid index if a changed file now exceeds the configured chunk limit

## Configuration

Configuration lives in `src/main/resources/application.yml` and can be overridden with environment variables.

| Environment variable | Default | Usage |
| --- | --- | --- |
| `REPO_ALLOWED_ROOT` | current working directory | Parent root that requested `repoPath` values must stay inside. |
| `REPO_MAX_FILE_SIZE_BYTES` | `1048576` | Maximum accepted file size before filtering rejects a file. |
| `EMBEDDING_ENABLED` | `true` | Enables local chunk/query embeddings. Set `false` for keyword-only local runs. |
| `EMBEDDING_PROVIDER` | `ollama` | Embedding provider. MVP supports Ollama. |
| `OLLAMA_BASE_URL` | `http://localhost:5534` | Ollama base URL used by the app. |
| `OLLAMA_EMBEDDING_MODEL` | `mxbai-embed-large` | Local embedding model. |
| `EMBEDDING_DIMENSIONS` | `1024` | Expected vector dimensions and pgvector column size. |
| `EMBEDDING_TIMEOUT_SECONDS` | `30` | Ollama request timeout. |
| `INDEXING_BATCH_SIZE` | `100` | Chunks persisted per indexing batch. |
| `INDEXING_FLUSH_INTERVAL` | `1` | Batch flush/clear interval. |
| `INDEXING_MAX_CHUNKS_PER_FILE` | `5000` | Guardrail for very large generated chunk counts. |
| `INDEXING_PROGRESS_LOG_INTERVAL` | `100` | Repository indexing progress log cadence. |
| `INDEXING_STRICT_CONSISTENCY_CHECK` | `false` | Fails repository indexing when the post-index consistency check finds issues. |
| `RETRIEVAL_CANDIDATE_MULTIPLIER` | `5` | Candidate expansion before stabilization and limiting. |
| `RETRIEVAL_MAX_CHUNKS_PER_FILE` | `3` | Maximum returned chunks from one file. |
| `RETRIEVAL_MAX_CONSECUTIVE_CHUNKS_PER_FILE` | `2` | Maximum consecutive chunks from one file. |
| `RETRIEVAL_KEYWORD_WEIGHT` | `0.4` | Hybrid keyword score weight. |
| `RETRIEVAL_SEMANTIC_WEIGHT` | `0.6` | Hybrid semantic score weight. |
| `CONTEXT_PACK_MAX_ESTIMATED_TOKENS` | `8000` | Approximate token budget for rendered context packs. |

Database defaults:

- `SPRING_DATASOURCE_URL=jdbc:postgresql://${POSTGRES_HOST:localhost}:${POSTGRES_PORT:5533}/${POSTGRES_DB:local_rag}`
- `POSTGRES_HOST=localhost`
- `POSTGRES_PORT=5533`
- `POSTGRES_DB=local_rag`
- `POSTGRES_USER=local_rag`
- `POSTGRES_PASSWORD=local_rag`

Docker Compose binds PostgreSQL and Ollama to `127.0.0.1` by default. If you change `POSTGRES_PORT` or `POSTGRES_DB`, the application default JDBC URL follows those same variables unless `SPRING_DATASOURCE_URL` is set explicitly.

### Scan Profiles

Scan profiles are built-in MVP heuristics for deciding which files are accepted before indexing. They are based on file names, directory/path segments, and extensions. Treat them as repository-specific tuning points, not universal classifications.

Built-in profiles:

- `all`: accepts supported backend, frontend, and documentation file types.
- `backend`: focuses on Java/JVM backend code and common backend configuration files.
- `frontend`: focuses on JavaScript/TypeScript, web UI, stylesheet, HTML, and frontend package/config files.
- `docs`: focuses on Markdown, AsciiDoc, text, and reStructuredText documentation.
- `tests`: accepts supported files that appear to be test files or live under test-related directories.

Usage guidance:

- Java/Spring repositories: start with `backend`; use `all` if documentation or frontend files are also relevant.
- Frontend repositories: start with `frontend`; use `all` when backend or docs context matters.
- Docs-only repositories: use `docs`.
- Tests-only investigation: use `tests`, then compare with `all` if helper code is missing.
- Mixed monorepos or unfamiliar repositories: use `all` first, then narrow the profile after reviewing Scan counts.

Always run Scan before indexing and check accepted/ignored counts. If a profile excludes files you expected to index, use `all` or adjust the hardcoded profile rules.

Current profile rules are implemented in:

- `src/main/java/com/daff/localrag/scanner/ScanProfile.java`
- `src/main/java/com/daff/localrag/scanner/RepositoryFileFilter.java`

Configurable profile definitions via YAML/env are not part of `v0.1.0`; they are planned as a post-MVP improvement.

## Filesystem Safety

Repository access is restricted because this tool reads local files and can expose their content through retrieval and context packs.

Safety model:

- every requested `repoPath` is canonicalized before scanning or indexing
- the resolved repository path must be an existing directory under `REPO_ALLOWED_ROOT`
- traversal and partial-prefix escapes are rejected
- the scanner does not follow symlinked files or directories
- blocked paths prevent scanning system and credential locations
- ignored directories and extensions skip build output, dependency folders, binaries, media, archives, logs, and local infrastructure data
- sensitive file names and key/certificate extensions are rejected

Default ignored directories include `.git`, `.idea`, `.vscode`, `target`, `build`, `dist`, `out`, `node_modules`, `.gradle`, `coverage`, credential directories, and local config directories.

Default blocked paths include `/`, `/bin`, `/etc`, `/proc`, `/run`, `/sbin`, `/sys`, `/System`, `/dev`, Docker runtime paths, and common credential directories such as `~/.ssh`, `~/.gnupg`, `~/.aws`, and `~/.docker`.

This is an application-level safety layer, not an operating-system sandbox. Use a narrow `REPO_ALLOWED_ROOT`.

## REST API

All examples assume the app is running at `http://localhost:8088`.

### Scan Repository

```http
POST /api/scan
Content-Type: application/json
```

```json
{
  "repoPath": "/path/to/repos/example",
  "profile": "backend"
}
```

```json
{
  "repoPath": "/path/to/repos/example",
  "filesFound": 42,
  "filesAccepted": 31,
  "filesIgnored": 11
}
```

### Index One Virtual Document

`POST /api/index` is useful for focused API testing. It indexes the supplied content under the supplied logical path.

```json
{
  "path": "src/main/java/example/Demo.java",
  "content": "class Demo { void run() {} }"
}
```

```json
{
  "path": "src/main/java/example/Demo.java",
  "indexed": true,
  "chunksStored": 1,
  "skipped": false,
  "unchanged": false
}
```

### Index Repository

```http
POST /api/index-repo
Content-Type: application/json
```

```json
{
  "repoPath": "/path/to/repos/example",
  "profile": "backend"
}
```

```json
{
  "repositoryRoot": "/path/to/repos/example",
  "profile": "backend",
  "scannedFiles": 42,
  "indexedFiles": 8,
  "updatedFiles": 2,
  "unchangedFiles": 30,
  "deletedFiles": 1,
  "skippedFiles": 1,
  "totalChunks": 120,
  "totalEmbeddings": 120,
  "batchCount": 2,
  "cleanupDurationMs": 15,
  "durationMs": 2400
}
```

### Retrieve Chunks

```http
POST /api/retrieve
Content-Type: application/json
```

```json
{
  "repoPath": "/path/to/repos/example",
  "profile": "backend",
  "query": "repository indexing flow",
  "limit": 5,
  "mode": "hybrid"
}
```

```json
{
  "query": "repository indexing flow",
  "limit": 5,
  "mode": "hybrid",
  "repositoryRoot": "/path/to/repos/example",
  "profile": "backend",
  "resultsCount": 1,
  "chunks": [
    {
      "repositoryRoot": "/path/to/repos/example",
      "profile": "backend",
      "path": "src/main/java/example/IndexingService.java",
      "chunkIndex": 0,
      "content": "class IndexingService { ... }",
      "startLine": 1,
      "endLine": 24,
      "charCount": 640,
      "score": 0.91,
      "keywordScore": 0.6,
      "semanticScore": 0.98
    }
  ]
}
```

Modes:

- `keyword`: deterministic keyword matching; does not require embeddings
- `semantic`: query embedding + pgvector similarity; requires embeddings
- `hybrid`: weighted keyword and semantic ranking; requires embeddings

When `mode` is omitted, keyword retrieval is used.

### Generate Context Pack

```http
POST /api/context-pack
Content-Type: application/json
```

```json
{
  "repoPath": "/path/to/repos/example",
  "profile": "backend",
  "query": "repository indexing flow",
  "limit": 5,
  "mode": "hybrid"
}
```

```json
{
  "query": "repository indexing flow",
  "limit": 5,
  "mode": "hybrid",
  "repositoryRoot": "/path/to/repos/example",
  "profile": "backend",
  "chunksCount": 1,
  "includedChunkCount": 1,
  "estimatedTokenCount": 220,
  "truncated": false,
  "markdown": "# Context Pack\n\n...",
  "chunks": [
    {
      "repositoryRoot": "/path/to/repos/example",
      "profile": "backend",
      "path": "src/main/java/example/IndexingService.java",
      "chunkIndex": 0,
      "startLine": 1,
      "endLine": 24,
      "score": 0.91,
      "content": "class IndexingService { ... }"
    }
  ]
}
```

The rendered Markdown is deterministic for the same indexed data, query, profile, retrieval mode, and configuration.

### Test Embeddings

```http
POST /api/embeddings/test
Content-Type: application/json
```

```json
{
  "text": "local embeddings smoke test"
}
```

```json
{
  "model": "mxbai-embed-large",
  "dimensions": 1024
}
```

`GET /api/embeddings/test?text=local%20embeddings%20smoke%20test` is also available.

### Validation Failure Example

```json
{
  "query": "repository indexing flow",
  "limit": 0
}
```

```json
{
  "timestamp": "2026-05-16T08:00:00Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Request validation failed",
  "path": "/api/retrieve",
  "fields": [
    {
      "field": "limit",
      "message": "limit must be between 1 and 50"
    }
  ]
}
```

### Filesystem Denial Example

If a repository path resolves outside `REPO_ALLOWED_ROOT`, the API returns `400 Bad Request` with the standard error envelope and a message explaining that the path is not allowed.

## Web UI

Open:

```text
http://localhost:8088/
```

The Web UI supports the expected local workflow:

- enter a repository path
- choose a profile
- scan to review accepted and ignored file counts
- index the repository and inspect sync counters
- retrieve scoped chunks with keyword, semantic, or hybrid mode
- preview a context pack
- copy or download the generated Markdown

The UI uses the REST APIs and displays validation, filesystem, indexing, retrieval, and embedding failures without stack traces.

## Testing

Run the test suite:

```bash
mvn test
```

Most tests use deterministic local test configuration with embeddings disabled or mocked. Docker is required for the PostgreSQL Testcontainers test.

Focused test commands:

```bash
mvn test -Dtest=IndexRetrieveContextPackLifecycleIntegrationTest,FilesystemSecurityIntegrationTest
mvn test -Dtest=PostgreSqlContainerSchemaIntegrationTest
mvn test -Dtest=EmbeddingControllerIntegrationTest,IndexingServiceEmbeddingIntegrationTest
```

Important coverage areas:

- repository scanning and filesystem security
- indexing lifecycle and incremental synchronization
- retrieval ranking and stabilization
- context pack rendering and truncation
- embedding success/failure behavior
- PostgreSQL schema, Flyway migrations, and pgvector availability
- Web UI page rendering and controller validation

## Troubleshooting

### Docker Is Not Running

`docker compose up -d` or the PostgreSQL Testcontainers test will fail if Docker is unavailable. Start Docker and rerun the command.

### Ollama Is Unavailable

Semantic and hybrid retrieval require Ollama when embeddings are enabled. Check:

```text
http://localhost:5534
```

If the model is missing, restart Docker Compose or pull it manually inside the Ollama environment:

```bash
ollama pull mxbai-embed-large
```

For keyword-only work, set:

```bash
EMBEDDING_ENABLED=false
```

### pgvector Issues

Use the provided Docker Compose database image. A plain PostgreSQL image without pgvector will fail Flyway migration because the schema uses the `vector` type.

### Repository Path Denied

Verify that:

- `REPO_ALLOWED_ROOT` points to the parent directory you intended
- `repoPath` is inside that root after symlink and canonical path resolution
- the path exists and is a directory
- the path is not one of the configured blocked paths

### Embedding Failures

Check `OLLAMA_BASE_URL`, `OLLAMA_EMBEDDING_MODEL`, `EMBEDDING_DIMENSIONS`, and `EMBEDDING_TIMEOUT_SECONDS`. The `/api/embeddings/test` endpoint verifies the configured model and returned vector size.

### Empty Retrieval Results

Confirm that:

- the repository was indexed after scanning
- the same `repoPath` and `profile` are used for retrieval
- `mode` matches available data; semantic/hybrid need stored embeddings
- the query terms or concepts appear in the indexed repository
- the selected profile did not filter out the relevant files

## MVP Limitations

- local-only execution; no remote repository indexing
- no Git integration or branch/history awareness
- no GitHub API or hosted code provider integration
- no auth, multi-user support, or permissions model
- no distributed indexing or background job orchestration
- approximate token estimation for context pack budgets
- local Ollama dependency for semantic and hybrid retrieval
- profile detection is file/path/extension based and intentionally simple
- profile rules are currently hardcoded; configurable profile definitions are planned
- supported file filtering focuses on common code and documentation files

## Postman

The Postman collection is stored under:

```text
doc/postman/local-rag-assistant.postman_collection.json
```

See `doc/postman/README_postman.md` for collection import and manual verification notes.

## License and Disclaimer

Local RAG Assistant is licensed under the MIT License. See `LICENSE` in the repository root.

The software is provided "as is", without warranty of any kind. The application reads local repository files and can expose indexed content through retrieval responses and generated context packs. Users are responsible for configuring a narrow `REPO_ALLOWED_ROOT`, avoiding sensitive content, and reviewing generated context before sharing it externally. See `DISCLAIMER.md` for the project disclaimer.

## Release Notes

See `doc/RELEASE.md` for the MVP release checklist, smoke test summary, release notes draft, roadmap, and known limitations.
