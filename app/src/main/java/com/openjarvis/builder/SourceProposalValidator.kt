package com.openjarvis.builder

/**
 * Lightweight safety gate for AI-authored source proposals.
 * This is not a Kotlin compiler and never claims that a proposal builds.
 */
object SourceProposalValidator {

    data class Result(val accepted: Boolean, val issues: List<String>)

    private val forbiddenPatterns = listOf(
        Regex("""\bRuntime\s*\.\s*getRuntime\s*\("""),
        Regex("""\bProcessBuilder\s*\("""),
        Regex("""\bDexClassLoader\b"""),
        Regex("""\bPathClassLoader\b"""),
        Regex("""\bInMemoryDexClassLoader\b"""),
        Regex("""\bSystem\s*\.\s*load(?:Library)?\s*\("""),
        Regex("""\bClass\s*\.\s*forName\s*\("""),
        Regex("""\bgetDeclared(?:Method|Field|Constructor)\s*\("""),
        Regex("""\bAccessibilityService\b"""),
        Regex("""\bREQUEST_INSTALL_PACKAGES\b""")
    )

    fun validate(original: String, proposed: String, relativePath: String): Result {
        val issues = mutableListOf<String>()
        val policy = SelfEvolutionPolicy.evaluate(relativePath, proposed)
        if (!policy.allowed) issues += policy.reason
        if (original.isBlank() || proposed.isBlank()) issues += "Source cannot be empty."
        if (proposed.length > 200_000) issues += "Proposal exceeds the size limit."
        if (original == proposed) issues += "The generated proposal contains no changes."
        if (relativePath.startsWith("/") || relativePath.contains("..") || relativePath.contains(":")) {
            issues += "Unsafe source path."
        }
        forbiddenPatterns.forEachIndexed { index, pattern ->
            if (pattern.containsMatchIn(proposed)) issues += "Proposal contains a restricted execution or privilege API (#${index + 1})."
        }

        val originalPackage = PACKAGE.find(original)?.groupValues?.getOrNull(1)
        val proposedPackage = PACKAGE.find(proposed)?.groupValues?.getOrNull(1)
        if (originalPackage != null && proposedPackage != originalPackage) {
            issues += "Package declaration changed."
        }

        val originalClass = DECLARATION.findAll(original).map { it.value }.toSet()
        val proposedClass = DECLARATION.findAll(proposed).map { it.value }.toSet()
        if (originalClass.isNotEmpty() && proposedClass.isEmpty()) {
            issues += "Original class or object declarations appear to have been removed."
        }

        return Result(issues.isEmpty(), issues)
    }

    private val PACKAGE = Regex("""(?m)^\s*package\s+([A-Za-z0-9_.]+)""")
    private val DECLARATION = Regex("""\b(?:class|object|interface|enum\s+class|data\s+class)\s+[A-Za-z_][A-Za-z0-9_]*""")
}
