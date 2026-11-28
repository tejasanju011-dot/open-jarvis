package com.openjarvis.builder

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceProposalValidatorTest {

    @Test
    fun acceptsSafeChangedSourceWithSamePackage() {
        val original = "package com.example\n\nclass Worker { fun run() = 1 }"
        val proposed = "package com.example\n\nclass Worker { fun run() = 2 }"
        assertTrue(SourceProposalValidator.validate(original, proposed, "src/Worker.kt").accepted)
    }

    @Test
    fun rejectsDynamicExecutionApis() {
        val original = "package com.example\nclass Worker"
        val proposed = "package com.example\nclass Worker { fun run() { Runtime.getRuntime().exec(\"id\") } }"
        assertFalse(SourceProposalValidator.validate(original, proposed, "src/Worker.kt").accepted)
    }

    @Test
    fun rejectsPackageChanges() {
        val original = "package com.example\nclass Worker"
        val proposed = "package com.other\nclass Worker { fun run() = Unit }"
        assertFalse(SourceProposalValidator.validate(original, proposed, "src/Worker.kt").accepted)
    }

    @Test
    fun rejectsUnchangedProposal() {
        val source = "package com.example\nclass Worker"
        assertFalse(SourceProposalValidator.validate(source, source, "src/Worker.kt").accepted)
    }

    @Test
    fun rejectsPathTraversal() {
        val original = "package com.example\nclass Worker"
        val proposed = "package com.example\nclass Worker { fun run() = Unit }"
        assertFalse(SourceProposalValidator.validate(original, proposed, "../Worker.kt").accepted)
    }
}
