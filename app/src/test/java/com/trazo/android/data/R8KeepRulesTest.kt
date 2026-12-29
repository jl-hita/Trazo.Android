package com.trazo.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Gson builds the API contracts by reflection, so every type a Retrofit interface sends or receives needs an R8 keep rule. Debug builds and
 * unit tests are not minified: a missing rule only shows as a crash in the published app.
 */
class R8KeepRulesTest {
    private val sources = File("src/main/java").walk().filter { it.extension == "kt" }.map { it.readText() }.toList()

    private val keeps = File("proguard-rules.pro").readLines()
        .mapNotNull { Regex("""^-keep class (com\.trazo\.[\w.$*]+)""").find(it.trim())?.groupValues?.get(1) }
        .map { rule -> Regex(rule.split("**").joinToString(".*") { part -> part.split("*").joinToString("[^.]*") { Regex.escape(it) } }) }

    @Test
    fun `every type sent or received through Retrofit is kept`() {
        val declared = sources.flatMap { source ->
            val pkg = Regex("""(?m)^package\s+([\w.]+)""").find(source)!!.groupValues[1]
            Regex("""(?m)^\s*(?:data |enum |sealed )?class\s+(\w+)""").findAll(source).map { it.groupValues[1] to "$pkg.${it.groupValues[1]}" }.toList()
        }.toMap()
        val used = sources.filter { "import retrofit2.http." in it }.flatMap { source ->
            (Regex("""Response<([\w.<>?, ]+)>""").findAll(source) + Regex("""@Body\s+\w+\s*:\s*([\w.<>?]+)""").findAll(source))
                .flatMap { Regex("""\w+""").findAll(it.groupValues[1]).map { name -> name.value } }.toList()
        }.toSet()
        val contracts = used.mapNotNull { declared[it] }
        assertTrue("The scan found no contracts", contracts.size > 50)
        assertEquals(emptyList<String>(), contracts.filter { name -> keeps.none { it.matches(name) } }.sorted())
    }
}
