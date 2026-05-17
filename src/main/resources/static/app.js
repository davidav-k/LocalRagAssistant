    const repoPath = document.getElementById('repoPath');
    const profile = document.getElementById('profile');
    const query = document.getElementById('query');
    const limit = document.getElementById('limit');
    const retrievalMode = document.getElementById('retrievalMode');

    const scopeSummary = document.getElementById('scope-summary');
    const scanButton = document.getElementById('scan-button');
    const indexButton = document.getElementById('index-button');
    const retrieveButton = document.getElementById('retrieve-button');
    const contextPackButton = document.getElementById('context-pack-button');
    const copyContextPackButton = document.getElementById('copy-context-pack-button');
    const downloadContextPackButton = document.getElementById('download-context-pack-button');

    const indexingStatus = document.getElementById('indexing-status');
    const retrievalStatus = document.getElementById('retrieval-status');
    const contextPackStatus = document.getElementById('context-pack-status');
    const scanError = document.getElementById('scan-error');
    const indexError = document.getElementById('index-error');
    const retrievalError = document.getElementById('retrieval-error');
    const contextPackError = document.getElementById('context-pack-error');
    const repoPathError = document.getElementById('repoPath-error');
    const queryError = document.getElementById('query-error');
    const limitError = document.getElementById('limit-error');
    const scanStats = document.getElementById('scan-stats');
    const indexStats = document.getElementById('index-stats');
    const retrievalSummary = document.getElementById('retrieval-summary');
    const retrievalResult = document.getElementById('retrieval-result');
    const contextPackSummary = document.getElementById('context-pack-summary');
    const contextPackMarkdown = document.getElementById('context-pack-markdown');

    let latestContextPackMarkdown = '';
    let storageStatus = {
        available: false,
        database: 'unknown',
        size: 'unavailable'
    };

    class ApiRequestError extends Error {
        constructor(message, fields) {
            super(message);
            this.name = 'ApiRequestError';
            this.fields = fields || [];
        }
    }

    function repositoryPayload() {
        return {
            repoPath: repoPath.value.trim(),
            profile: profile.value
        };
    }

    function queryPayload() {
        const payload = {
            query: query.value.trim(),
            limit: Number(limit.value),
            mode: retrievalMode.value
        };
        const scopedRepoPath = repoPath.value.trim();
        if (scopedRepoPath) {
            payload.repoPath = scopedRepoPath;
            payload.profile = profile.value;
        }
        return payload;
    }

    function validateRepositoryInput() {
        clearFieldErrors([repoPath]);
        if (!repoPath.value.trim()) {
            setFieldError(repoPath, repoPathError, 'Repository path is required.');
            return 'Repository path is required for scanning and indexing.';
        }
        return '';
    }

    function validateQueryInput() {
        clearFieldErrors([query, limit]);
        if (!query.value.trim()) {
            setFieldError(query, queryError, 'Query is required.');
            return 'Query is required.';
        }
        const parsedLimit = Number(limit.value);
        if (!Number.isInteger(parsedLimit) || parsedLimit < 1 || parsedLimit > 50) {
            setFieldError(limit, limitError, 'Limit must be between 1 and 50.');
            return 'Limit must be between 1 and 50.';
        }
        return '';
    }

    async function postJson(url, payload) {
        const response = await fetch(url, {
            method: 'POST',
            headers: {'Content-Type': 'application/json'},
            body: JSON.stringify(payload)
        });
        const text = await response.text();
        const data = parseResponseBody(text);
        if (!response.ok) {
            throw new ApiRequestError(toUserMessage(response, data), Array.isArray(data.fields) ? data.fields : []);
        }
        return data;
    }

    async function getJson(url) {
        const response = await fetch(url);
        const text = await response.text();
        const data = parseResponseBody(text);
        if (!response.ok) {
            throw new ApiRequestError(toUserMessage(response, data), Array.isArray(data.fields) ? data.fields : []);
        }
        return data;
    }

    function parseResponseBody(text) {
        if (!text) {
            return {};
        }
        try {
            return JSON.parse(text);
        } catch (error) {
            return {message: text};
        }
    }

    function toUserMessage(response, data) {
        const fields = Array.isArray(data.fields)
            ? data.fields.map((field) => `${humanFieldName(field.field)}: ${field.message}`).join('; ')
            : '';
        const message = cleanErrorMessage(data.message || data.error || response.statusText || 'Request failed');
        return fields ? `${message} (${fields})` : message;
    }

    function setBusy(buttons, busy, message, statusElement) {
        buttons.forEach((button) => {
            button.disabled = busy;
        });
        if (statusElement) {
            statusElement.textContent = message;
            statusElement.classList.toggle('busy', busy);
        }
    }

    function updateContextPackActions() {
        const hasMarkdown = Boolean(latestContextPackMarkdown);
        copyContextPackButton.disabled = !hasMarkdown;
        downloadContextPackButton.disabled = !hasMarkdown;
    }

    function showError(element, message) {
        element.classList.add('error');
        element.textContent = message;
        element.hidden = false;
    }

    function showNotice(element, message) {
        element.classList.remove('error');
        element.textContent = message;
        element.hidden = false;
    }

    function clearError(element) {
        element.textContent = '';
        element.hidden = true;
        element.classList.add('error');
    }

    function setFieldError(input, element, message) {
        input.setAttribute('aria-invalid', 'true');
        element.textContent = message;
        element.hidden = false;
    }

    function clearFieldErrors(inputs) {
        inputs.forEach((input) => {
            input.removeAttribute('aria-invalid');
            const element = document.getElementById(`${input.id}-error`);
            if (element) {
                element.textContent = '';
                element.hidden = true;
            }
        });
    }

    function showRequestError(container, error) {
        if (error instanceof ApiRequestError) {
            applyApiFieldErrors(error.fields);
        }
        showError(container, cleanErrorMessage(error.message || String(error)));
    }

    function applyApiFieldErrors(fields) {
        fields.forEach((field) => {
            const target = fieldElement(field.field);
            if (target) {
                setFieldError(target.input, target.error, field.message || 'Invalid value.');
            }
        });
    }

    function fieldElement(fieldName) {
        if (fieldName === 'repoPath') {
            return {input: repoPath, error: repoPathError};
        }
        if (fieldName === 'query') {
            return {input: query, error: queryError};
        }
        if (fieldName === 'limit') {
            return {input: limit, error: limitError};
        }
        return null;
    }

    function humanFieldName(fieldName) {
        if (fieldName === 'repoPath') {
            return 'repository path';
        }
        return fieldName || 'field';
    }

    function cleanErrorMessage(message) {
        if (!message) {
            return 'Request failed.';
        }
        if (message.includes('Repository path must be under allowed root')) {
            return 'Repository path must stay under the configured allowed root.';
        }
        if (message.includes('\n') || message.includes('\tat ')) {
            return message.split('\n')[0];
        }
        return message;
    }

    function renderStats(container, stats) {
        container.replaceChildren();
        stats.forEach(([label, value]) => {
            const item = document.createElement('div');
            item.className = 'stat';
            const labelElement = document.createElement('span');
            labelElement.className = 'stat-label';
            labelElement.textContent = label;
            const valueElement = document.createElement('span');
            valueElement.className = 'stat-value';
            valueElement.textContent = value == null || value === '' ? '-' : String(value);
            item.append(labelElement, valueElement);
            container.appendChild(item);
        });
    }

    function renderEmptyStats() {
        renderStats(scanStats, [
            ['Repository', '-'],
            ['Profile', profile.value],
            ['Found', '-'],
            ['Accepted', '-'],
            ['Ignored', '-']
        ]);
        renderStats(indexStats, [
            ['Repository', '-'],
            ['Profile', profile.value],
            ['Scanned files', '-'],
            ['Indexed files', '-'],
            ['Updated files', '-'],
            ['Unchanged files', '-'],
            ['Skipped files', '-'],
            ['Deleted stale docs', '-'],
            ['Total chunks', '-'],
            ['Embeddings', '-'],
            ['Database size', storageStatus.size],
            ['Duration', '-']
        ]);
        renderSummary(retrievalSummary, 'No retrieval run yet.', []);
        renderSummary(contextPackSummary, 'No context pack generated yet.', []);
    }

    function renderDatabaseSize() {
        const stats = Array.from(indexStats.querySelectorAll('.stat'));
        const databaseSizeStat = stats.find((stat) => stat.querySelector('.stat-label')?.textContent === 'Database size');
        if (databaseSizeStat) {
            const valueElement = databaseSizeStat.querySelector('.stat-value');
            if (valueElement) {
                valueElement.textContent = storageStatus.size || 'unavailable';
            }
        }
    }

    function renderSummary(container, title, stats) {
        container.replaceChildren();
        const heading = document.createElement('h3');
        heading.textContent = title;
        container.appendChild(heading);
        if (stats.length > 0) {
            const statsContainer = document.createElement('div');
            statsContainer.className = 'stats';
            container.appendChild(statsContainer);
            renderStats(statsContainer, stats);
        }
    }

    function renderChunks(data) {
        const chunks = Array.isArray(data.chunks) ? data.chunks : [];
        renderSummary(retrievalSummary, 'Retrieval Summary', [
            ['Mode', data.mode || retrievalMode.value],
            ['Repository', data.repositoryRoot || 'global'],
            ['Profile', data.profile || 'global'],
            ['Results', data.resultsCount || 0],
            ['Limit', data.limit || limit.value]
        ]);

        retrievalResult.replaceChildren();
        if (chunks.length === 0) {
            const empty = document.createElement('div');
            empty.className = 'message';
            empty.textContent = 'No retrieval results matched this query and scope.';
            retrievalResult.appendChild(empty);
            return;
        }

        const seen = new Set();
        let renderedChunkCount = 0;
        chunks.forEach((chunk) => {
            const key = [
                chunk.repositoryRoot || '',
                chunk.profile || '',
                chunk.path,
                chunk.chunkIndex,
                chunk.startLine,
                chunk.endLine
            ].join(':');
            if (seen.has(key)) {
                return;
            }
            seen.add(key);
            renderedChunkCount += 1;

            const article = document.createElement('article');
            article.className = 'chunk';

            const title = document.createElement('h3');
            title.textContent = `${renderedChunkCount}. ${chunk.path}`;

            const meta = document.createElement('div');
            meta.className = 'chunk-meta';
            [
                `mode ${data.mode || retrievalMode.value}`,
                `chunk ${chunk.chunkIndex}`,
                `lines ${chunk.startLine}-${chunk.endLine}`,
                `score ${formatScore(chunk.score)}`,
                `keyword ${formatScore(chunk.keywordScore)}`,
                `semantic ${formatScore(chunk.semanticScore)}`
            ].forEach((value) => {
                const pill = document.createElement('span');
                pill.className = 'meta-pill';
                pill.textContent = value;
                meta.appendChild(pill);
            });

            const details = document.createElement('details');
            details.className = 'code-window';
            details.open = (chunk.charCount || 0) <= 1600;

            const summary = document.createElement('summary');
            summary.textContent = `Code (${chunk.charCount || 0} chars)`;

            const content = document.createElement('pre');
            content.textContent = chunk.content || '';

            details.append(summary, content);
            article.append(title, meta, details);
            retrievalResult.appendChild(article);
        });
    }

    function formatScore(score) {
        if (typeof score !== 'number' || !Number.isFinite(score)) {
            return '0';
        }
        return score.toFixed(6);
    }

    function formatDuration(durationMs) {
        if (typeof durationMs !== 'number' || !Number.isFinite(durationMs)) {
            return '-';
        }
        if (durationMs < 1000) {
            return `${durationMs} ms`;
        }
        return `${(durationMs / 1000).toFixed(2)} s`;
    }

    function updateScopeSummary() {
        const path = repoPath.value.trim();
        scopeSummary.textContent = path ? `${path} (${profile.value})` : 'global until a repository path is provided';
    }

    async function refreshStorageStatus() {
        try {
            storageStatus = await getJson('/api/status/storage');
        } catch (error) {
            storageStatus = {
                available: false,
                database: 'unknown',
                size: 'unavailable'
            };
        }
    }

    scanButton.addEventListener('click', async () => {
        if (scanButton.disabled) {
            return;
        }
        clearError(scanError);
        const validationError = validateRepositoryInput();
        if (validationError) {
            showError(scanError, validationError);
            return;
        }

        setBusy([scanButton, indexButton], true, 'Scanning repository...', indexingStatus);
        try {
            const data = await postJson('/api/scan', repositoryPayload());
            renderStats(scanStats, [
                ['Repository', data.repoPath],
                ['Profile', profile.value],
                ['Found', data.filesFound],
                ['Accepted', data.filesAccepted],
                ['Ignored', data.filesIgnored]
            ]);
            if (data.filesAccepted === 0) {
                showNotice(scanError, 'Repository scan found no accepted files for this profile.');
            }
            indexingStatus.textContent = data.filesAccepted === 0 ? 'Scan complete: no accepted files' : 'Scan complete';
        } catch (error) {
            showRequestError(scanError, error);
            indexingStatus.textContent = 'Scan failed';
        } finally {
            setBusy([scanButton, indexButton], false, indexingStatus.textContent, indexingStatus);
        }
    });

    indexButton.addEventListener('click', async () => {
        if (indexButton.disabled) {
            return;
        }
        clearError(indexError);
        const validationError = validateRepositoryInput();
        if (validationError) {
            showError(indexError, validationError);
            return;
        }

        setBusy([scanButton, indexButton], true, 'Indexing repository...', indexingStatus);
        try {
            const data = await postJson('/api/index-repo', repositoryPayload());
            renderStats(indexStats, [
                ['Repository', data.repositoryRoot],
                ['Profile', data.profile],
                ['Scanned files', data.scannedFiles],
                ['Indexed files', data.indexedFiles],
                ['Updated files', data.updatedFiles],
                ['Unchanged files', data.unchangedFiles],
                ['Skipped files', data.skippedFiles],
                ['Deleted stale docs', data.deletedFiles],
                ['Total chunks', data.totalChunks],
                ['Embeddings', data.totalEmbeddings],
                ['Database size', storageStatus.size],
                ['Batches', data.batchCount],
                ['Cleanup', formatDuration(data.cleanupDurationMs)],
                ['Duration', formatDuration(data.durationMs)]
            ]);
            refreshStorageStatus().then(renderDatabaseSize);
            indexingStatus.textContent = data.scannedFiles === 0 ? 'Indexing complete: no accepted files' : 'Indexing complete';
        } catch (error) {
            showRequestError(indexError, error);
            indexingStatus.textContent = 'Indexing failed';
        } finally {
            setBusy([scanButton, indexButton], false, indexingStatus.textContent, indexingStatus);
        }
    });

    retrieveButton.addEventListener('click', async () => {
        if (retrieveButton.disabled) {
            return;
        }
        clearError(retrievalError);
        const validationError = validateQueryInput();
        if (validationError) {
            showError(retrievalError, validationError);
            return;
        }

        setBusy([retrieveButton, contextPackButton], true, 'Retrieving chunks...', retrievalStatus);
        retrievalResult.replaceChildren();
        try {
            const data = await postJson('/api/retrieve', queryPayload());
            renderChunks(data);
            retrievalStatus.textContent = 'Retrieval complete';
        } catch (error) {
            showRequestError(retrievalError, error);
            retrievalStatus.textContent = 'Retrieval failed';
        } finally {
            setBusy([retrieveButton, contextPackButton], false, retrievalStatus.textContent, retrievalStatus);
        }
    });

    contextPackButton.addEventListener('click', async () => {
        if (contextPackButton.disabled) {
            return;
        }
        clearError(contextPackError);
        const validationError = validateQueryInput();
        if (validationError) {
            showError(contextPackError, validationError);
            return;
        }

        setBusy([retrieveButton, contextPackButton], true, 'Generating context pack...', contextPackStatus);
        copyContextPackButton.disabled = true;
        downloadContextPackButton.disabled = true;
        contextPackMarkdown.textContent = 'Generating context pack...';
        latestContextPackMarkdown = '';
        try {
            const data = await postJson('/api/context-pack', queryPayload());
            latestContextPackMarkdown = data.markdown || '';
            renderSummary(contextPackSummary, 'Context Pack Summary', [
                ['Mode', data.mode],
                ['Repository', data.repositoryRoot || 'global'],
                ['Profile', data.profile || 'global'],
                ['Candidate chunks', data.chunksCount],
                ['Included chunks', data.includedChunkCount],
                ['Estimated tokens', data.estimatedTokenCount],
                ['Truncated', data.truncated ? 'yes' : 'no']
            ]);
            contextPackMarkdown.textContent = latestContextPackMarkdown || 'Context pack is empty for this query and scope.';
            contextPackStatus.textContent = data.truncated ? 'Context pack ready: truncated' : 'Context pack ready';
        } catch (error) {
            showRequestError(contextPackError, error);
            contextPackMarkdown.textContent = 'Context pack generation failed.';
            contextPackStatus.textContent = 'Context pack failed';
        } finally {
            setBusy([retrieveButton, contextPackButton], false, contextPackStatus.textContent, contextPackStatus);
            updateContextPackActions();
        }
    });

    copyContextPackButton.addEventListener('click', async () => {
        if (!latestContextPackMarkdown) {
            contextPackStatus.textContent = 'No context pack to copy';
            return;
        }
        try {
            await navigator.clipboard.writeText(latestContextPackMarkdown);
            contextPackStatus.textContent = 'Markdown copied';
        } catch (error) {
            contextPackStatus.textContent = 'Copy failed';
        }
    });

    downloadContextPackButton.addEventListener('click', () => {
        if (!latestContextPackMarkdown) {
            contextPackStatus.textContent = 'No context pack to download';
            return;
        }
        const blob = new Blob([latestContextPackMarkdown], {type: 'text/markdown;charset=utf-8'});
        const link = document.createElement('a');
        link.href = URL.createObjectURL(blob);
        link.download = 'context-pack.md';
        link.click();
        setTimeout(() => URL.revokeObjectURL(link.href), 1000);
        contextPackStatus.textContent = 'Download prepared';
    });

    repoPath.addEventListener('input', () => {
        clearFieldErrors([repoPath]);
        updateScopeSummary();
    });
    query.addEventListener('input', () => clearFieldErrors([query]));
    limit.addEventListener('input', () => clearFieldErrors([limit]));
    profile.addEventListener('change', updateScopeSummary);
    renderEmptyStats();
    refreshStorageStatus().then(renderDatabaseSize);
    updateScopeSummary();
    updateContextPackActions();
