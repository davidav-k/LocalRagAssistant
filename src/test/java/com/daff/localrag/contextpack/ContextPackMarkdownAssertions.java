package com.daff.localrag.contextpack;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

final class ContextPackMarkdownAssertions {

    private static final Set<String> SUPPORTED_LANGUAGE_FENCES = Set.of(
            "java",
            "markdown",
            "xml",
            "yaml",
            "json",
            "javascript",
            "typescript",
            "html",
            "css",
            "properties",
            "sql",
            "text"
    );

    private ContextPackMarkdownAssertions() {
    }

    static void assertValid(String markdown) {
        assertThat(markdown).doesNotContain("\r");
        assertThat(count(markdown, "```")).as("fenced code blocks must be balanced").isEven();
        boolean insideFence = false;
        for (String line : markdown.lines().toList()) {
            if (line.startsWith("```")) {
                if (!insideFence && line.length() > 3) {
                    assertThat(line).matches("`{3,}[a-z]+");
                    String language = line.replaceFirst("^`{3,}", "");
                    assertThat(SUPPORTED_LANGUAGE_FENCES).contains(language);
                }
                insideFence = !insideFence;
                continue;
            }
            if (!insideFence) {
                if (line.startsWith("#")) {
                    assertThat(line).matches("#{1,6} .+");
                }
                assertThat(line).doesNotMatch(".*\\s+$");
            }
        }
        assertThat(markdown).doesNotContain("\n## File: ``\n");
        assertThat(markdown).doesNotContain("\n\n\n\n");
        assertThat(markdown).doesNotEndWith("```");
        assertThat(markdown).endsWith("\n");
    }

    static void assertFileHeaderCount(String markdown, String fileHeader, int expectedCount) {
        assertThat(count(markdown, fileHeader)).isEqualTo(expectedCount);
    }

    static int count(String value, String needle) {
        int count = 0;
        int from = 0;
        while (from < value.length()) {
            int index = value.indexOf(needle, from);
            if (index < 0) {
                return count;
            }
            count++;
            from = index + needle.length();
        }
        return count;
    }
}
