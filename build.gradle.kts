import javax.xml.parsers.DocumentBuilderFactory

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.jvm) apply false
}

tasks.register("architectureCheck") {
    group = "verification"
    description = "Verify hexagonal module boundaries and offline flavor isolation."
    doLast {
        val violations = mutableListOf<String>()
        val forbiddenCoreImports = listOf(
            Regex("""^\s*import\s+android\."""),
            Regex("""^\s*import\s+androidx\."""),
            Regex("""^\s*import\s+com\.google\.ai\.edge\.litertlm\."""),
            Regex("""^\s*import\s+fi\.iki\.elonen\."""),
        )
        listOf(file("core/domain/src"), file("core/application/src")).forEach { dir ->
            if (dir.exists()) {
                dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { kt ->
                    kt.readLines().forEachIndexed { idx, line ->
                        if (forbiddenCoreImports.any { it.containsMatchIn(line) }) {
                            violations += "${kt.path}:${idx + 1}: forbidden core import: $line"
                        }
                    }
                }
            }
        }
        val featureDir = file("app/src/main/java/org/opensanum/app/feature")
        val forbiddenFeatureImports = listOf(
            Regex("""^\s*import\s+android\.database\.sqlite\."""),
            Regex("""^\s*import\s+com\.google\.ai\.edge\.litertlm\."""),
            Regex("""^\s*import\s+fi\.iki\.elonen\."""),
        )
        if (featureDir.exists()) {
            featureDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { kt ->
                kt.readLines().forEachIndexed { idx, line ->
                    if (forbiddenFeatureImports.any { it.containsMatchIn(line) }) {
                        violations += "${kt.path}:${idx + 1}: forbidden feature import: $line"
                    }
                }
            }
        }
        val offlineSrc = file("app/src/offline")
        if (offlineSrc.exists()) {
            offlineSrc.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { kt ->
                if (kt.readText().contains("NanoHTTPD")) {
                    violations += "${kt.path}: offline flavor must not reference NanoHTTPD"
                }
            }
            val offlineManifest = file("app/src/offline/AndroidManifest.xml")
            if (!offlineManifest.exists() || !offlineManifest.readText().contains("tools:node=\"remove\"")) {
                violations += "app/src/offline/AndroidManifest.xml must remove INTERNET permission"
            }
        }
        if (violations.isNotEmpty()) {
            throw GradleException("Architecture boundary violations:\n" + violations.joinToString("\n"))
        }
    }
}

tasks.register("i18nParityCheck") {
    group = "verification"
    description = "Verify 100% key and placeholder parity across all 7 Latin locales."
    doLast {
        val locales = listOf("values", "values-ca", "values-es", "values-fr", "values-de", "values-it", "values-pt")
        val factory = DocumentBuilderFactory.newInstance()
        val placeholderRegex = Regex("""%(\d+\$)?[dsfg]""")
        val localeMaps = mutableMapOf<String, Map<String, String>>()
        for (locale in locales) {
            val xmlFile = file("app/src/main/res/$locale/strings.xml")
            if (!xmlFile.exists()) throw GradleException("Missing $xmlFile")
            val doc = factory.newDocumentBuilder().parse(xmlFile)
            val nodes = doc.getElementsByTagName("string")
            val map = linkedMapOf<String, String>()
            for (i in 0 until nodes.length) {
                val el = nodes.item(i)
                val name = el.attributes.getNamedItem("name").nodeValue
                val text = el.textContent ?: ""
                if (text.isBlank()) throw GradleException("Blank string '$name' in $locale")
                map[name] = text
            }
            localeMaps[locale] = map
        }
        val base = localeMaps.getValue("values")
        val errors = mutableListOf<String>()
        for ((locale, map) in localeMaps) {
            if (locale == "values") continue
            val missing = base.keys - map.keys
            val extra = map.keys - base.keys
            if (missing.isNotEmpty()) errors += "$locale missing keys: $missing"
            if (extra.isNotEmpty()) errors += "$locale extra keys: $extra"
            for ((key, baseVal) in base) {
                val targetVal = map[key] ?: continue
                val basePh = placeholderRegex.findAll(baseVal).map { it.value }.sorted().toList()
                val targetPh = placeholderRegex.findAll(targetVal).map { it.value }.sorted().toList()
                if (basePh != targetPh) {
                    errors += "$locale/$key placeholder mismatch: expected $basePh, got $targetPh"
                }
            }
        }
        if (errors.isNotEmpty()) {
            throw GradleException("i18n parity check failed:\n" + errors.joinToString("\n"))
        }
    }
}

tasks.register("secretScanCheck") {
    group = "verification"
    description = "Scan source, scripts, and docs for accidental secrets or tokens."
    doLast {
        val patterns = listOf(
            Regex("""hf_[A-Za-z0-9]{20,}"""),
            Regex("""-----BEGIN [A-Z ]*PRIVATE KEY-----"""),
            Regex("""AIza[0-9A-Za-z\-_]{35}"""),
            Regex("""Bearer\s+[A-Za-z0-9\-_]{24,}"""),
        )
        val findings = mutableListOf<String>()
        listOf("app/src", "core", "scripts", "docs", ".github").forEach { rootPath ->
            val rootDir = file(rootPath)
            if (rootDir.exists()) {
                rootDir.walkTopDown()
                    .filter { it.isFile && it.extension in setOf("kt", "java", "xml", "kts", "ps1", "sh", "md", "json", "py", "yml", "yaml") }
                    .filter { !it.path.contains("${File.separator}build${File.separator}") }
                    .forEach { f ->
                        f.readLines().forEachIndexed { idx, line ->
                            if (patterns.any { it.containsMatchIn(line) }) {
                                findings += "${f.path}:${idx + 1}"
                            }
                        }
                    }
            }
        }
        if (findings.isNotEmpty()) {
            throw GradleException("Potential secrets detected in:\n" + findings.joinToString("\n"))
        }
    }
}

tasks.register("qualityCheck") {
    group = "verification"
    description = "Run all architecture, i18n, secret scan, unit tests, and Android lint gates."
    dependsOn(
        "architectureCheck",
        "i18nParityCheck",
        "secretScanCheck",
        ":core:domain:test",
        ":core:application:test",
        ":app:testOfflineDebugUnitTest",
        ":app:testConnectedDebugUnitTest",
        ":app:lintOfflineDebug",
        ":app:lintConnectedDebug",
    )
}
