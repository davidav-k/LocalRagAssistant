package com.daff.localrag.web.request;

public final class ValidationMessages {

    public static final String REPOSITORY_PATH_REQUIRED = "repository path must not be blank";
    public static final String PROFILE_REQUIRED = "profile must not be blank";
    public static final String QUERY_REQUIRED = "query must not be blank";
    public static final String LIMIT_REQUIRED = "limit is required";
    public static final String LIMIT_RANGE = "limit must be between 1 and 50";
    public static final String PATH_REQUIRED = "path must not be blank";
    public static final String SOURCE_PATH_REQUIRED = "sourcePath must not be blank";
    public static final String CONTENT_REQUIRED = "content is required";
    public static final String MAX_CHARS_POSITIVE = "maxCharsPerChunk must be greater than 0";
    public static final String OVERLAP_POSITIVE_OR_ZERO = "overlapChars must be greater than or equal to 0";
    public static final String EMBEDDING_TEXT_REQUIRED = "text must not be blank";

    private ValidationMessages() {
    }
}
