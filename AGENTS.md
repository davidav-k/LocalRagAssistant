# AI AGENTS CONTEXT

This file defines the working context and constraints for AI agents in this repository.

Agents must read and follow this document before making changes.
# Local RAG Assistant Project Instructions

- Use `com.daff.localrag` as the root Java package for all application and test code.

You are working on a local-only RAG assistant for software repositories.

Main goal:
Build a Java/Spring Boot application that indexes a local filesystem repository and generates compact, relevant Markdown context packs for ChatGPT/Codex.

Core principle:
RAG does not replace LLMs. It prepares precise, minimal, relevant context for them.

The application must:
- Work only with local repositories.
- Accept a local repoPath.
- Read repository files in read-only mode.
- Never modify the indexed target repository.
- Index code and documentation into PostgreSQL + pgvector.
- Use local embeddings through Ollama.
- Support semantic and hybrid retrieval.
- Generate deterministic context-pack.md files for LLM consumption.
- Provide a simple web UI.

Tech stack:
- Java 21
- Spring Boot 3.5.x
- Maven
- PostgreSQL 16
- pgvector
- Ollama
- Embedding model: mxbai-embed-large
- Direct RestClient integration for Ollama embeddings
- Thymeleaf for simple Web UI
- Docker Compose for local infrastructure

Architecture pipeline:
Local Repo
→ RepositoryScanner
→ FileFilter
→ ChunkingService
→ IndexingService
→ pgvector
→ RetrievalService
→ ContextPackService
→ context-pack.md

Main components:
- RepositoryScanner
- FileFilter
- ChunkingService
- IndexingService
- RetrievalService
- ContextPackService
- REST API
- Web UI
- Incremental indexing by content hash
- Hybrid search

Development approach:
Work incrementally in small, safe, testable steps.

Each task must:
- Be self-contained.
- Modify only the relevant files.
- Avoid unrelated refactoring.
- Preserve already working behavior.
- Include or update tests when reasonable.
- Keep the MVP simple.
- Avoid over-engineering.

Important constraints:
- No GitHub API.
- No tokens.
- No external repository access.
- No cloud embeddings.
- No modification of the indexed repository.
- Validate and restrict filesystem access.
- Avoid indexing sensitive/system paths.
- Ignore:
    - .git
    - target
    - build
    - node_modules
    - binaries
    - images
    - archives
    - logs

Profiles:
The assistant should support profile-based indexing and retrieval:
- all
- backend
- frontend
- docs
- tests

Context pack output:
Generated context must be:
- Markdown
- compact
- structured
- deterministic
- LLM-friendly
- minimal but sufficient

Preferred implementation order:
1. Project skeleton
2. Docker infrastructure and configuration
3. Repository scanning
4. File filtering
5. Chunking
6. Indexing with embeddings
7. Retrieval
8. Context pack generation
9. Web UI
10. Incremental indexing
11. Hybrid search
12. Hardening and tests

Coding guidelines:
- Use clean architecture principles.
- Keep services modular and testable.
- Prefer explicit configuration over hidden magic.
- Keep controllers thin.
- Put business logic in services/use cases.
- Use meaningful metadata for chunks.
- Keep names clear and domain-specific.
- Prefer simple MVP solutions first.
- Do not introduce unnecessary abstractions.
- Do not change public behavior unless the prompt asks for it.

Database expectations:
Use PostgreSQL 16 with pgvector.
Store chunks with useful metadata:
- repository path or repository id
- relative file path
- profile
- language/type if detectable
- chunk index
- content hash
- content
- embedding
- created/updated timestamps where useful

Local development:
The app should be runnable locally with Docker Compose for PostgreSQL/pgvector and Ollama running locally.

Prompt execution rules:
When receiving a task prompt:
1. Read the existing code first.
2. Understand current structure before editing.
3. Make the smallest correct change.
4. Do not rewrite large parts unless explicitly requested.
5. Keep the target repository read-only.
6. Add tests where the change is testable.
7. After changes, explain:
    - what was changed
    - which files were changed
    - how to test it
    - any assumptions or limitations

Execution policy:

- Never perform large refactoring unless explicitly requested.
- Never modify unrelated files.
- Always keep changes minimal and focused.
- Prefer adding over rewriting.
- Stop after completing the requested step.
