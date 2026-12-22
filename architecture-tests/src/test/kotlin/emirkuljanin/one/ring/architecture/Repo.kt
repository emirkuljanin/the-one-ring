package emirkuljanin.one.ring.architecture

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.container.KoScope
import com.lemonappdev.konsist.api.declaration.KoFileDeclaration
import org.junit.jupiter.api.Assertions.assertTrue
import java.io.File

/** Shared access to the repository's sources for every rule test. */
internal object Repo {
    val root: File = File(System.getProperty("repo.root") ?: error("repo.root system property missing"))

    /**
     * Every Kotlin file in the repo except this module (whose rules quote forbidden words) and other sessions'
     * checkouts in .claude/worktrees, which run these rules on themselves.
     */
    val scope: KoScope by lazy {
        Konsist.scopeFromProject().slice {
            !it.unixPath.contains("/architecture-tests/") && !it.relativePath.startsWith(".claude/worktrees/")
        }
    }

    /** Files that ship in the app: no test source sets, no :core-testing. */
    val production: List<KoFileDeclaration> by lazy { scope.files.filter { it.isProduction } }

    fun file(relative: String): File = File(root, relative)

    fun rustSources(): List<File> =
        file("rust/ring-bridge/src").walkTopDown().filter { it.isFile && it.extension == "rs" }.toList()
}

internal val KoFileDeclaration.unixPath: String get() = path.replace('\\', '/')

internal val KoFileDeclaration.isProduction: Boolean
    get() = !sourceSetName.contains("test", ignoreCase = true) &&
        !unixPath.contains("/core-testing/") &&
        !unixPath.contains("/src/test/")

internal val KoFileDeclaration.isCommonMain: Boolean get() = sourceSetName == "commonMain"

internal val KoFileDeclaration.relativePath: String
    get() = unixPath.substringAfter(Repo.root.path.replace('\\', '/') + "/")

/**
 * Fails with a message that names the rule, says where it's documented, and lists every
 * violation. Agents read this output, so keep it actionable.
 */
internal fun assertNoViolations(rule: String, docs: String, violations: List<String>) {
    assertTrue(violations.isEmpty()) {
        buildString {
            appendLine("Architecture rule broken: $rule")
            appendLine("See: $docs")
            violations.sorted().forEach { appendLine("  - $it") }
        }
    }
}
