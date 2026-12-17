package local.zhuyin.ime

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

// Compares CodeTable with the output of common.convert of the Kindle version.
// Make the expected files first (see README, "Compare with the Kindle version"):
//   luajit tools/kindle-compare.lua <koreader-zhuyin dir> <dir>
// The folder comes from the environment variable ZHUYIN_COMPARE_DIR (default C:/_NoBak/zhuyin-android).
// The test is skipped when the files are missing.
class KindleCompareTest {
    private val dir = File(System.getenv("ZHUYIN_COMPARE_DIR") ?: "C:/_NoBak/zhuyin-android")

    private class Expected(val candidates: Map<String, List<String>>, val collisions: Map<String, List<String>>)

    private fun load(name: String): Expected {
        val cands = LinkedHashMap<String, List<String>>()
        val coll = LinkedHashMap<String, List<String>>()
        for (line in File(dir, name).readText(Charsets.UTF_8).lines()) {
            if (line.isEmpty()) continue
            val f = line.split('\t')
            if (f[0] == "#COLLISION") coll[f[1]] = f[2].split(' ')
            else cands[f[0]] = f[1].split(' ')
        }
        return Expected(cands, coll)
    }

    private fun compare(name: String, table: CodeTable): Triple<Int, Int, Int> {
        val exp = load(name)
        var compared = 0
        var different = 0
        val problems = ArrayList<String>()
        for ((code, list) in exp.candidates) {
            compared++
            val mine = table.candidatesFor(code)
            if (mine != list) {
                different++
                if (problems.size < 5) problems.add("$code: kindle=${list.take(8)} android=${mine.take(8)}")
            }
        }
        // Codes only on the Android side count as different too.
        val extra = table.candidates.keys.filter { !exp.candidates.containsKey(it) }
        different += extra.size
        compared += extra.size
        // Collisions: same codes and same readings.
        var collCompared = 0
        for ((code, readings) in exp.collisions) {
            collCompared++
            val mine = table.collisions.firstOrNull { it.code == code }?.readings
            if (mine != readings) {
                different++
                problems.add("collision $code: kindle=$readings android=$mine")
            }
        }
        if (table.collisions.size != exp.collisions.size) {
            different++
            problems.add("collision count: kindle=${exp.collisions.size} android=${table.collisions.size}")
        }
        val summary = "$name: codes compared=$compared, collisions compared=$collCompared, different=$different"
        File(dir, "compare-$name").writeText(summary + "\n" + problems.joinToString("\n") + "\n", Charsets.UTF_8)
        assertEquals(summary + "\n" + problems.joinToString("\n"), 0, different)
        return Triple(compared, collCompared, different)
    }

    @Test
    fun dachenMatchesKindle() {
        assumeTrue("missing ${dir}/kindle-dachen.txt", File(dir, "kindle-dachen.txt").exists())
        val r = compare("kindle-dachen.txt", EngineTest.dachen)
        assertTrue(r.first > 1000)
    }

    @Test
    fun hsuMatchesKindle() {
        assumeTrue("missing ${dir}/kindle-hsu.txt", File(dir, "kindle-hsu.txt").exists())
        val r = compare("kindle-hsu.txt", EngineTest.hsu)
        assertTrue(r.first > 1000)
        assertEquals(16, r.second)
    }
}
