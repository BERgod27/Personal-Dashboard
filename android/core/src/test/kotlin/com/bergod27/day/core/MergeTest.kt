package com.bergod27.day.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json

class MergeTest {
    private fun merged(base: String, mine: String, theirs: String) =
        merge(Json.parseToJsonElement(base), Json.parseToJsonElement(mine), Json.parseToJsonElement(theirs)).toString()

    @Test
    fun `things added on both sides are all kept`() = assertEquals(
        """{"tasks":[{"id":"a"},{"id":"c"},{"id":"b"}],"notes":{"mon":"x","wed":"z","tue":"y"}}""",
        merged(
            base = """{"tasks":[{"id":"a"}],"notes":{"mon":"x"}}""",
            mine = """{"tasks":[{"id":"a"},{"id":"b"}],"notes":{"mon":"x","tue":"y"}}""",
            theirs = """{"tasks":[{"id":"a"},{"id":"c"}],"notes":{"mon":"x","wed":"z"}}""",
        ),
    )

    @Test
    fun `different fields of one item are both kept, and mine wins on the same field`() = assertEquals(
        """[{"id":"a","title":"mine","done":true}]""",
        merged("""[{"id":"a","title":"old","done":false}]""", """[{"id":"a","title":"mine","done":false}]""", """[{"id":"a","title":"theirs","done":true}]"""),
    )

    @Test
    fun `a delete counts unless the other side changed the item`() = assertEquals(
        """[{"id":"b","n":2},{"id":"c","n":2}]""",
        merged(
            base = """[{"id":"a","n":1},{"id":"b","n":1},{"id":"c","n":1},{"id":"d","n":1}]""",
            mine = """[{"id":"c","n":2},{"id":"d","n":1}]""",      // a and b deleted here, c changed here
            theirs = """[{"id":"a","n":1},{"id":"b","n":2}]""",      // c and d deleted there, b changed there
        ),
    )

    @Test
    fun `lists without ids are taken whole`() {
        assertEquals("""["x","y"]""", merged("""["x"]""", """["x","y"]""", """["x","z"]"""))
        assertEquals("""[{"id":"a"},{"id":"a","n":2}]""", merged("""[]""", """[{"id":"a"},{"id":"a","n":2}]""", """[{"id":"b"}]"""), "repeated ids")
    }

    @Test
    fun `without a common version nothing is lost`() = assertEquals(
        """{"events":[{"id":"b"},{"id":"a"}],"schema":1}""",
        merge(null, parseObject("""{"events":[{"id":"a"}]}"""), parseObject("""{"events":[{"id":"b"}],"schema":1}""")).toString(),
    )
}
