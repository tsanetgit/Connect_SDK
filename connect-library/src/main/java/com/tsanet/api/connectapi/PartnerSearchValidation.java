package com.tsanet.api.connectapi;

public final class PartnerSearchValidation {
    public static final int MAX_KEYWORD_SEARCH_LENGTH = 100;
    // The semantic members below serve only the deprecated PartnersFacade#searchPartnersSemantic,
    // and are removed with it.
    @Deprecated(forRemoval = true)
    public static final int MAX_SEMANTIC_QUERY_LENGTH = 500;
    @Deprecated(forRemoval = true)
    public static final int MIN_SEMANTIC_LIMIT = 1;
    @Deprecated(forRemoval = true)
    public static final int MAX_SEMANTIC_LIMIT = 50;
    @Deprecated(forRemoval = true)
    public static final int DEFAULT_SEMANTIC_LIMIT = 10;

    private PartnerSearchValidation() {
    }

    public record ValidationResult(boolean valid, String message) {
        public static ValidationResult ok() {
            return new ValidationResult(true, null);
        }

        public static ValidationResult invalid(String message) {
            return new ValidationResult(false, message);
        }
    }

    public static ValidationResult validateKeywordSearch(String searchTerm) {
        if (searchTerm == null || searchTerm.isBlank()) {
            return ValidationResult.invalid("Partner search term must not be empty.");
        }
        String trimmed = searchTerm.strip();
        if (trimmed.isEmpty()) {
            return ValidationResult.invalid("Partner search term must not be empty.");
        }
        if (trimmed.length() > MAX_KEYWORD_SEARCH_LENGTH) {
            return ValidationResult.invalid(
                "Partner search term exceeds maximum length of " + MAX_KEYWORD_SEARCH_LENGTH + " characters."
            );
        }
        return ValidationResult.ok();
    }

    /** @deprecated Serves only the deprecated semantic partner search, and is removed with it. */
    @Deprecated(forRemoval = true)
    public static ValidationResult validateSemanticQuery(String query) {
        if (query == null || query.isBlank()) {
            return ValidationResult.invalid("Semantic partner search query must not be empty.");
        }
        String trimmed = query.strip();
        if (trimmed.isEmpty()) {
            return ValidationResult.invalid("Semantic partner search query must not be empty.");
        }
        if (trimmed.length() > MAX_SEMANTIC_QUERY_LENGTH) {
            return ValidationResult.invalid(
                "Semantic partner search query exceeds maximum length of " + MAX_SEMANTIC_QUERY_LENGTH + " characters."
            );
        }
        return ValidationResult.ok();
    }

    /** @deprecated Serves only the deprecated semantic partner search, and is removed with it. */
    @Deprecated(forRemoval = true)
    public static ValidationResult validateSemanticLimit(Integer limit) {
        if (limit == null) {
            return ValidationResult.ok();
        }
        if (limit < MIN_SEMANTIC_LIMIT || limit > MAX_SEMANTIC_LIMIT) {
            return ValidationResult.invalid(
                "Semantic search limit must be between " + MIN_SEMANTIC_LIMIT + " and " + MAX_SEMANTIC_LIMIT + "."
            );
        }
        return ValidationResult.ok();
    }
}
