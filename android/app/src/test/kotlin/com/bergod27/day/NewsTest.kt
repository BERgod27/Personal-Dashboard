package com.bergod27.day

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.bergod27.day.core.Area
import com.bergod27.day.core.Camera
import com.bergod27.day.core.Dashboard
import com.bergod27.day.core.GlobeView
import com.bergod27.day.core.Story
import com.bergod27.day.core.Topic
import com.bergod27.day.core.placed
import java.io.ByteArrayOutputStream
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** A made-up newsroom of a few papers. */
class NewsTest : AppTest(LocalDateTime.now().toString()) {
    private val portugal = Topic("portugal", "Portugal")
    private val world = Topic("world", "World")
    private val business = Topic("business", "Business")
    private val sports = Topic("sports", "Sports")

    private fun article(minutesAgo: Long, title: String, link: String, summary: String = "", picture: String = "") =
        "<item><title>$title</title><link>https://$link</link><description>$summary</description>" + (if (picture.isEmpty()) "" else """<enclosure url="https://$picture" type="image/jpeg"/>""") +
            "<pubDate>${DateTimeFormatter.RFC_1123_DATE_TIME.format(now.minusMinutes(minutesAgo).atZone(ZoneId.systemDefault()))}</pubDate></item>"
    private fun feed(vararg articles: String) = "<rss version=\"2.0\"><channel>${articles.joinToString("")}</channel></rss>"

    init {
        server.news(listOf(portugal, world, business, sports), mapOf(
            "Público" to (portugal to feed(
                article(40, "Tempestade deixa milhares de casas sem luz em Lisboa", "publico.example/luz", "A Proteção Civil pede que se evite a zona ribeirinha.", "publico.example/luz.jpg"),
                article(200, "Metro do Porto abre a linha nova depois de cinco anos de obras", "publico.example/metro"),
                article(330, "Há mais estudantes nas residências universitárias este ano", "publico.example/residencias"),
            )),
            "RTP Notícias" to (portugal to feed(article(55, "Lisboa: tempestade deixa milhares de casas sem luz", "rtp.example/luz"), article(90, "Comboios voltam a circular na Linha do Norte", "rtp.example/comboios"))),
            "Observador" to (portugal to feed(article(75, "Milhares de casas sem luz em Lisboa depois da tempestade", "observador.example/luz"))),
            "JN" to (portugal to feed(article(20, "Tempestade em Lisboa: milhares de casas ainda sem luz", "jn.example/luz"))),
            "BBC News" to (world to feed(
                article(120, "Peace talks on Ukraine resume in Kyiv after a ten-day pause", "bbc.example/talks"),
                article(260, "Night buses return to Tokyo after thirty years", "bbc.example/tokyo"),
                article(1700, "Museum in Madrid gives back a painting stolen in 1978", "bbc.example/madrid"),
            )),
            "Reuters" to (world to feed(article(100, "Peace talks on Ukraine resume in Kyiv", "reuters.example/talks"))),
            "ECO" to (business to null),
            "Record" to (sports to feed(
                article(400, "Seleção de andebol ganha em Copenhaga e segue em frente", "record.example/andebol"),
                article(500, "Benfica prepara a segunda volta com quatro reforços", "record.example/benfica"),
                article(600, "Clássico de hóquei termina empatado", "record.example/hoquei"),
            )),
        ))
    }

    override val images = Pictures { address ->
        if (address == "https://publico.example/luz.jpg") ByteArrayOutputStream().also { out ->
            Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(70, 90, 120)) }.compress(Bitmap.CompressFormat.PNG, 100, out)
        }.toByteArray() else null
    }

    private fun openNews(tab: String? = null): Dashboard {
        val phone = signedIn()
        button("News").performClick()
        waitFor("Updated ")
        if (tab != null) choose(tab)
        return phone
    }

    /** Also where the bar's end hides part of the name. */
    private fun choose(tab: String) = tab(tab).performSemanticsAction(SemanticsActions.OnClick)
    private fun tab(name: String) = screen.onNode(hasText(name) and isSelectable())

    @Test
    fun `read the front page and a topic`() {
        openNews()
        waitFor("Updated just now")
        pictures("news-top", 2)
        scrollTo("Full coverage · 4 sources")
        tap(button("Full coverage · 4 sources"))
        scrollTo("Tempestade em Lisboa: milhares de casas ainda sem luz")
        tap(button("Hide full coverage"))
        waitFor("Tempestade em Lisboa: milhares de casas ainda sem luz", gone = true)
        scrollTo("Lisboa: tempestade deixa milhares de casas sem luz")
        tap(button("Lisboa: tempestade deixa milhares de casas sem luz"))
        scrollTo("Tempestade deixa milhares de casas sem luz em Lisboa")
        tap(button("Tempestade deixa milhares de casas sem luz em Lisboa"))
        assertEquals(listOf("https://rtp.example/luz", "https://publico.example/luz"), opened)

        scrollTo("Benfica")
        screen.onNode(hasText("Clássico de hóquei termina empatado")).assertDoesNotExist()
        scrollTo("More top stories")
        tap(button("More top stories"))
        scrollTo("Clássico de hóquei termina empatado")
        scrollTo("Há mais estudantes nas residências universitárias este ano")   // only one from a topic too many for the front page
        scrollTo("Latest")
        scrollTo("More Portugal")
        tap(button("More Portugal"))
        waitFor("4 stories")
        tab("Portugal").assertIsSelected()
        picture("news-topic")
        scrollTo("Há mais estudantes nas residências universitárias este ano")
        scrollTo("Latest in Portugal")
        assertEquals("portugal", ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("news", Context.MODE_PRIVATE).getString("topic", null))   // for the next time
    }

    @Test
    fun `look into a source, search, and lose the connection`() {
        openNews()
        button("8 sources · 1 failed").performClick()
        picture("news-sources")
        tap(button("ECO"))
        waitFor("No headlines this time")
        waitFor("Did not load this time (fetch failed). The other sources still update.")
        tap(button("BBC News"))
        waitFor("3 headlines from BBC News")
        tap(button("Clear"))
        waitFor("3 headlines from BBC News", gone = true)

        named("Search headlines").performClick()
        field("Search headlines").performTextInput("lisboa")
        waitFor("4 headlines match “lisboa”")
        picture("news-search")
        field("Search headlines").performTextInput(" metro")
        waitFor("No headlines match")
        goBack()
        waitFor("Tempestade deixa milhares de casas sem luz em Lisboa")
        field("Search headlines").assertDoesNotExist()

        server.stop()
        now = now.plusHours(75)
        named("Refresh now").performClick()
        waitFor("Updated 3 d ago · offline snapshot")
        waitFor("Tempestade deixa milhares de casas sem luz em Lisboa")
        choose("Globe")
        waitFor("No story from the last 48 hours names a place.")
        picture("news-offline")
    }

    // ---------------------------------------------------------------- the globe

    private val globe get() = screen.onNode(hasContentDescription("Globe with", substring = true))
    private val card = SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion) and hasAnyDescendant(hasContentDescription("Next story"))

    /** The globe as it must be when [camera] is right: above the card, on its whole width. */
    private fun view(camera: Camera): GlobeView = with(screen.density) {
        val stage = globe.fetchSemanticsNode().boundsInRoot
        GlobeView(Area(0.0, 0.0, stage.width.toDp().value.toDouble(), (screen.onNode(card).fetchSemanticsNode().boundsInRoot.top - stage.top).toDp().value.toDouble()), camera)
    }

    private val Density.middle get() = Offset(164.dp.toPx(), 90.dp.toPx())
    private fun Density.at(point: Pair<Double, Double>) = Offset(point.first.dp.toPx(), point.second.dp.toPx())

    /** Touches where [camera] has a story's place, and expects that story on the card. Returns how the globe is after that. */
    private fun touch(story: Story, camera: Camera): Camera {
        val spot = view(camera).find(story.place!!)!!
        globe.performTouchInput { click(at(spot)) }
        shows(story)
        return camera.over(story.place!!, camera.zoom)
    }

    private fun shows(story: Story) = screen.onNode(hasText(story.lead.title) and hasAnyAncestor(card)).assertExists()

    @Test
    fun `turn the globe to where it happened`() {
        val phone = openNews("Globe")
        val placed = phone.news.state.value.news!!.placed(48, now.atZone(ZoneId.systemDefault()).toInstant())
        assertEquals(listOf("Lisbon", "Kyiv", "Porto", "Tokyo", "Copenhagen", "Madrid"), placed.map { it.place!!.name })
        val (lisbon, kyiv, porto, tokyo, copenhagen) = placed
        shows(lisbon)
        picture("news-globe")

        var camera = touch(kyiv, Camera.WHOLE.over(lisbon.place!!, 1.0))
        val radius = view(camera).radius
        globe.performTouchInput { down(middle); moveBy(Offset(-90.dp.toPx(), 0f)); moveBy(Offset(0f, 30.dp.toPx())); up() }
        camera = touch(tokyo, camera.turned(-90.0, 0.0, radius).turned(0.0, 30.0, radius))
        val top = globe.fetchSemanticsNode().boundsInRoot.top
        globe.performTouchInput { down(middle); repeat(5) { moveBy(Offset(0f, -20.dp.toPx())) }; moveBy(Offset.Zero, 200); up() }   // up and down scrolls the page
        assertTrue(globe.fetchSemanticsNode().boundsInRoot.top < top - 100)
        camera = touch(kyiv, camera)

        globe.performTouchInput {
            val step = Offset(10.dp.toPx(), 0f)
            pinch(middle - step, middle - step * 3f, middle + step, middle + step * 3f)
        }
        camera = touch(copenhagen, camera.zoomed(3.0))
        globe.performTouchInput { doubleClick(middle / 2f) }   // beside the pins
        camera = touch(kyiv, camera.zoomed(1.6))
        picture("news-globe-near")

        named("Next story").performClick()   // comes at least as near as the globe is already
        shows(porto)
        camera = camera.over(porto.place!!, camera.zoom)
        repeat(2) { named("Zoom in").performClick() }   // until Lisbon has a pin of its own
        camera = touch(lisbon, camera.zoomed(1.5).zoomed(1.5))
        named("Zoom out").performClick()
        named("Show the whole globe").performClick()
        camera = touch(copenhagen, camera.copy(zoom = 1.0))

        scrollTo("Museum in Madrid")
        tap(button("Museum in Madrid gives back a painting stolen in 1978"))
        shows(placed[5])
        assertEquals(124f, with(screen.density) { globe.fetchSemanticsNode().boundsInRoot.top.toDp().value }, 1f)   // the globe is back, right below the bars
        scrollTo("Where it happened")
        tap(button("24 h"))   // Madrid is longer ago
        shows(lisbon)
        tap(button("6 h"))
        waitFor("The 4 top stories that name a place.")
        named("Previous story").performClick()
        shows(tokyo)
    }

    @Test
    @Config(qualifiers = "+land")
    fun `read the news on a turned phone`() {
        openNews()
        pictures("news-land", 3)
        choose("Globe")
        scrollTo("Night buses return to Tokyo")
        tap(button("Night buses return to Tokyo after thirty years"))
        picture("news-land-globe")
    }
}
