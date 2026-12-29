// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

// Stops the build when a module resolves a library that is not approved.
// The rules are explained in gradle/approved-dependencies.txt.

abstract class CheckDependencies : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val approvedFile: RegularFileProperty

    @get:Input
    abstract val roots: MapProperty<String, ResolvedComponentResult>

    @get:OutputFile
    abstract val report: RegularFileProperty

    // No library from these groups (or below them) ever, not even if someone approves it in the list.
    private val nonFree =
        listOf(
            "com.google.android.gms",
            "com.google.android.play",
            "com.google.android.ads",
            "com.google.android.libraries",
            "com.google.ads",
            "com.google.firebase",
            "com.google.mlkit",
            "com.android.billingclient",
            "com.android.installreferrer",
            "com.crashlytics",
            "com.facebook",
            "com.huawei",
            "com.amazon",
        )

    @TaskAction
    fun check() {
        val lines =
            approvedFile
                .get()
                .asFile
                .readLines()
                .map { it.substringBefore('#').trim() }
                .filter { it.isNotEmpty() }
        val direct = lines.filter { it.count { c -> c == ':' } == 2 }.toSet()
        val indirect = lines.filter { it.count { c -> c == ':' } == 1 }.toSet()
        val unreadable = lines - direct - indirect
        val problems = sortedSetOf<String>()
        unreadable.forEach { problems += "approved-dependencies.txt: cannot read \"$it\"" }

        val found = sortedSetOf<String>()
        roots.get().forEach { (configuration, root) ->
            val asked =
                root.dependencies
                    .filterNot { it.isConstraint }
                    .filterIsInstance<ResolvedDependencyResult>()
                    .mapNotNull { it.selected.id as? ModuleComponentIdentifier }
                    .map { "${it.group}:${it.module}:${it.version}" }
                    .toSet()
            val seen = mutableSetOf<ComponentIdentifier>()
            val queue = ArrayDeque(listOf(root))
            while (queue.isNotEmpty()) {
                val component = queue.removeFirst()
                if (!seen.add(component.id)) continue
                component.dependencies.forEach {
                    when (it) {
                        is ResolvedDependencyResult -> queue += it.selected
                        is UnresolvedDependencyResult -> problems += "${it.requested}: not found ($configuration)"
                    }
                }
                val id = component.id as? ModuleComponentIdentifier ?: continue
                val name = "${id.group}:${id.module}:${id.version}"
                found += name
                if (nonFree.any { id.group == it || id.group.startsWith("$it.") }) {
                    problems += "$name: from a non-free group ($configuration)"
                } else if (name !in direct) {
                    if (name in asked) {
                        problems += "$name: not an approved direct dependency ($configuration)"
                    } else if ("${id.group}:${id.module}" !in indirect && "${id.group}:*" !in indirect) {
                        problems += "$name: pulled in by another library, not approved ($configuration)"
                    }
                }
            }
        }
        if (problems.isNotEmpty()) {
            throw GradleException(
                "Libraries that are not approved (see THIRD_PARTY.md and gradle/approved-dependencies.txt):\n  " +
                    problems.joinToString("\n  "),
            )
        }
        report.get().asFile.writeText(found.joinToString("\n", postfix = "\n"))
        logger.lifecycle("${found.size} libraries checked, all approved.")
    }
}

val checkDependencies =
    tasks.register<CheckDependencies>("checkDependencies") {
        group = "verification"
        description = "Fails on a library that is not in gradle/approved-dependencies.txt or not free."
        approvedFile = rootProject.layout.projectDirectory.file("gradle/approved-dependencies.txt")
        report = layout.buildDirectory.file("reports/dependencies.txt")
    }

configurations.configureEach {
    if (name.endsWith("untimeClasspath") && isCanBeResolved) {
        val root = incoming.resolutionResult.rootComponent
        val configuration = name
        checkDependencies.configure { roots.put(configuration, root) }
    }
}

// Every build runs it, not only CI.
tasks.matching { it.name == "preBuild" || it.name == "check" }.configureEach { dependsOn(checkDependencies) }
