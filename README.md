# Local RAG Assistant

Local RAG Assistant is a local-only Java/Spring Boot application for preparing compact repository context for LLMs.

It scans a local filesystem repository, filters and chunks source/documentation files, stores them in PostgreSQL with pgvector, uses local Ollama embeddings,
and generates deterministic Markdown context packs for LLM (Codex, Gemini, Claude etc.) consumption. It provides a Web UI and REST API for manual and programmatic interaction.

The application is intended for developer workflows where an LLM needs relevant project context, but the repository itself stays local and read-only.

Main features:

- local repository scanning and indexing
- profiles: `all`, `backend`, `frontend`, `docs`, `tests`
- keyword, semantic, and hybrid retrieval
- Markdown context pack generation
- Web UI and REST API
- PostgreSQL + pgvector + Ollama via Docker Compose

Scan profiles:

The built-in profiles `all`, `backend`, `frontend`, `docs`, and `tests` are default MVP heuristics. They are based on file names, paths, and extensions, so they may not fit every repository structure. For unfamiliar or mixed repositories, start with `all`; otherwise run Scan first and check accepted/ignored counts before indexing.

Current profile rules are implemented in `src/main/java/com/daff/localrag/scanner/ScanProfile.java` and `src/main/java/com/daff/localrag/scanner/RepositoryFileFilter.java`. Configurable profile definitions via YAML/env are not part of `v0.1.0`; they are a post-MVP improvement.

Detailed documentation: [doc/README_detailed.md](doc/README_detailed.md)

MVP release notes: [doc/RELEASE.md](doc/RELEASE.md)

## License and Disclaimer

This project is licensed under the MIT License. See [LICENSE](LICENSE).

The software is provided "as is", without warranty of any kind. Because the application reads local repository files and can render their content into context packs, review indexed repositories and generated output before sharing it with any external tool or service. See [DISCLAIMER.md](DISCLAIMER.md).
