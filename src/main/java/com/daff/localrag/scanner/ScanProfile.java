package com.daff.localrag.scanner;

import java.util.Arrays;
import java.util.List;

public enum ScanProfile {
    ALL("all"),
    BACKEND("backend"),
    FRONTEND("frontend"),
    DOCS("docs"),
    TESTS("tests");

    private static final List<String> SUPPORTED_VALUES = Arrays.stream(values())
            .map(ScanProfile::value)
            .toList();

    private final String value;

    ScanProfile(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    public static List<String> supportedValues() {
        return SUPPORTED_VALUES;
    }

    public static ScanProfile from(String value) {
        return Arrays.stream(values())
                .filter(profile -> profile.value.equals(value))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "Unsupported scan profile '%s'. Supported profiles: %s".formatted(value, SUPPORTED_VALUES)
                ));
    }
}
