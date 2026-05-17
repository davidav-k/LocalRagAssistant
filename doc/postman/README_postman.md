# Postman Collection

This directory contains the manual verification collection for the Local RAG Assistant MVP.

## Prerequisites

Start local infrastructure:

```bash
docker compose up -d
```

Start the application:

```bash
mvn spring-boot:run
```

The app should be available at:

```text
http://127.0.0.1:8088
```

## Import

1. Open Postman.
2. Select `Import`.
3. Import:

```text
doc/postman/local-rag-assistant.postman_collection.json
```

4. Review collection variables:

```text
baseUrl = http://127.0.0.1:8088
repoPath = /path/to/repos/example
profile = backend
```

Set `repoPath` to a local repository under `REPO_ALLOWED_ROOT`.

## Suggested Run Order

Run the requests in collection order for the most predictable manual check:

1. `GET /`
2. `POST /api/chunk - valid content`
3. `POST /api/index - first index`
4. `POST /api/index - same content skipped`
5. `POST /api/index - changed content reindexed`
6. `POST /api/scan - current repo`
7. `POST /api/index-repo - valid repo indexing`
8. Retrieval requests
9. Context pack requests
10. Embedding diagnostic requests
11. Invalid input requests

The index requests intentionally reuse a generated `indexPath` variable so first-index, unchanged, and changed-content behavior can be checked in sequence.

## Expected Results

- Valid chunking returns `200 OK` and a positive chunk count.
- First indexing returns `indexed=true`, `skipped=false`, and `chunksStored > 0`.
- Reindexing the same content returns `indexed=false`, `skipped=false`, `unchanged=true`, and `chunksStored=0`.
- Changed content reindexes and stores replacement chunks.
- Repository scanning returns file counters.
- Repository indexing returns synchronization counters, including scanned, indexed, updated, unchanged, deleted, skipped, chunk, embedding, batch, cleanup, and duration fields.
- Retrieval returns a deterministic result envelope with `chunks`.
- Context pack generation returns Markdown plus context pack counters.
- Embedding diagnostics return the configured model and vector dimensions, not the vector itself.

## Error Format

REST errors use a shared JSON envelope:

```json
{
  "timestamp": "2026-05-16T08:00:00Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Request validation failed",
  "path": "/api/index",
  "fields": [
    {
      "field": "path",
      "message": "path must not be blank"
    }
  ]
}
```

For non-field errors, `fields` is an empty array.

## Notes

- Semantic and hybrid requests require embeddings to be enabled and available.
- `POST /api/index-repo` should be run before scoped retrieval and context pack checks.
- The no-match retrieval and context pack requests use generated unique queries so previous indexing does not accidentally satisfy them.

## License

The project is distributed under the MIT License. See the repository root `LICENSE` and `DISCLAIMER.md` files.
