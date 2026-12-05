package com.cinemora.app

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cinemora.app.core.data.metadata.PersonCredit
import com.cinemora.app.core.data.metadata.PersonFilter
import com.cinemora.app.core.data.metadata.Tmdb
import com.cinemora.app.core.data.sources.NodeStyle
import com.cinemora.app.core.data.sources.SourceNode
import com.cinemora.app.core.data.sources.WebDav
import com.cinemora.app.core.model.Title
import com.cinemora.app.core.model.TitleType
import com.cinemora.app.core.player.AgePlate
import com.cinemora.app.core.player.AgeRating
import com.cinemora.app.core.security.MemorySecretStore
import com.cinemora.app.feature.discover.BestOf
import com.cinemora.app.feature.discover.BrowseSpec
import com.cinemora.app.feature.discover.DiscoverState
import com.cinemora.app.feature.person.PersonFacts
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
class Release171Test {

    // ---------- age ratings ----------

    @Test fun certificationPrefersIndiaThenUsThenUk() {
        val movie = Json.parseToJsonElement(
            """{"release_dates":{"results":[
              {"iso_3166_1":"US","release_dates":[{"type":1,"certification":"PG-13"},{"type":3,"certification":"R","descriptors":["Violence","Language"]}]},
              {"iso_3166_1":"IN","release_dates":[{"type":3,"certification":"","descriptors":[]}]},
              {"iso_3166_1":"GB","release_dates":[{"type":3,"certification":"15"}]}
            ]}}"""
        ).jsonObject
        val r = Tmdb.contentRating(movie)!!
        assertEquals("India has no certificate here, so the US theatrical one", "R", r.code)
        assertEquals("US", r.country)
        assertEquals(listOf("Violence", "Language"), r.reasons)

        val withIndia = Json.parseToJsonElement(
            """{"release_dates":{"results":[
              {"iso_3166_1":"GB","release_dates":[{"type":3,"certification":"15"}]},
              {"iso_3166_1":"IN","release_dates":[{"type":3,"certification":"UA 16+"}]}
            ]}}"""
        ).jsonObject
        assertEquals("UA 16+", Tmdb.contentRating(withIndia)!!.code)

        val tv = Json.parseToJsonElement(
            """{"content_ratings":{"results":[{"iso_3166_1":"FR","rating":"16"},{"iso_3166_1":"GB","rating":"15","descriptors":["Strong language"]}]}}"""
        ).jsonObject
        assertEquals("15", Tmdb.contentRating(tv)!!.code)
        assertNull("only countries we know the boards of", Tmdb.contentRating(Json.parseToJsonElement("""{"content_ratings":{"results":[{"iso_3166_1":"FR","rating":"16"}]}}""").jsonObject))
        assertNull(Tmdb.contentRating(Json.parseToJsonElement("{}").jsonObject))
    }

    @Test fun ageRatingTravelsAsOneString() {
        val text = AgeRating.encode("A", listOf("Violence", "Drug | alcohol use", " "))
        assertEquals("A|Violence|Drug / alcohol use", text)
        val r = AgeRating.decode(text)!!
        assertEquals("A", r.code)
        assertEquals("Violence · Drug / alcohol use", r.reasonLine)
        assertNull(AgeRating.decode(null)); assertNull(AgeRating.decode(" | "))
        assertNull(AgeRating.decode("U")!!.reasonLine)
        assertEquals("tt0944947", AgeRating.titleOf("tt0944947:3:9"))
        assertNull("files have no rating", AgeRating.titleOf("content://media/1"))
        assertEquals(6_000L, AgeRating.SHOW_MS)
    }

    @Test fun agePlateOverVideo() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val root = FrameLayout(activity).apply { setBackgroundColor(0xFF2A3440.toInt()) }
        val plate = AgePlate.build(activity, null)
        AgePlate.bind(plate, AgeRating("UA 16+", listOf("Violence", "Strong language", "Drug use")))
        plate.visibility = View.VISIBLE
        val d = activity.resources.displayMetrics.density
        root.addView(plate, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START).apply {
            topMargin = (28 * d).toInt(); marginStart = (36 * d).toInt()
        })
        activity.setContentView(root)
        assertEquals("Rated UA 16+: Violence · Strong language · Drug use", plate.contentDescription)
        root.captureRoboImage("build/outputs/roborazzi/player_age_plate.png")
    }

    // ---------- people ----------

    private fun credit(id: String, name: String, year: String?, dept: String = "Acting", role: String? = "Gabbar", pop: Double = 1.0, type: TitleType = TitleType.Movie) =
        PersonCredit(Title(id, type, name, year = year), role, dept, year, pop)

    @Test fun personFilterKeepsRealWorkOnly() {
        assertTrue("a film with few votes still counts", PersonFilter.keep("movie", listOf(18), "Gabbar Singh"))
        assertTrue(PersonFilter.keep("tv", listOf(18), "Inspector"))
        assertFalse("talk show", PersonFilter.keep("tv", listOf(10767), "Guest"))
        assertFalse("reality TV", PersonFilter.keep("tv", listOf(10764), "Contestant"))
        assertFalse("news", PersonFilter.keep("tv", listOf(10763), null))
        assertFalse("playing themselves", PersonFilter.keep("movie", listOf(99), "Himself"))
        assertFalse(PersonFilter.keep("movie", emptyList(), "Self - Host"))
        assertTrue("voice roles are work", PersonFilter.keep("movie", listOf(16), "Himself (voice)"))
        assertFalse(PersonFilter.keep("person", emptyList(), null))
        assertTrue(PersonFilter.isAwardShow("67th Filmfare Awards"))

        val merged = PersonFilter.merge(listOf(
            credit("tt1", "Sholay", "1975", role = "Gabbar"),
            credit("tt1", "Sholay", "1975", role = "Gabbar Singh"),
            credit("tt1", "Sholay", "1975", dept = "Directing", role = "Director"),
            credit("tt2", "Untitled", null),
            credit("tt3", "Filmfare Awards", "1980"),
            credit("tt4", "Shatranj Ke Khilari", "1977", pop = 3.0),
        ))
        assertEquals(listOf("Untitled", "Shatranj Ke Khilari", "Sholay", "Sholay"), merged.map { it.title.name })
        assertEquals("Gabbar · Gabbar Singh", merged.first { it.title.id == "tt1" && it.department == "Acting" }.role)
    }

    @Test fun personFacts() {
        val today = LocalDate.of(2026, 12, 5)
        assertEquals("12 Nov 1940", PersonFacts.date("1940-11-12"))
        assertEquals("1940", PersonFacts.date("1940"))
        assertEquals(51, PersonFacts.age("1940-11-12", "1992-07-27", today))
        assertEquals("Born 12 Nov 1940 · Died 27 Jul 1992, aged 51", PersonFacts.lifeLine("1940-11-12", "1992-07-27", today))
        assertEquals("Age 38 · Born 12 Apr 1988", PersonFacts.lifeLine("1988-04-12", null, today))
        assertNull(PersonFacts.lifeLine(null, null, today))
        val films = listOf(credit("a", "A", "1973"), credit("b", "B", "1992"), credit("c", "C", null), credit("d", "D", "2030"))
        assertEquals("1973–1992", PersonFacts.yearsActive(films, "1992-07-27", today))
        assertEquals("2019–now", PersonFacts.yearsActive(listOf(credit("a", "A", "2019"), credit("b", "B", "2026")), null, today))
        assertNull(PersonFacts.yearsActive(emptyList(), null, today))
        assertEquals("1 title", PersonFacts.count(1, "title"))
        assertEquals("2 titles", PersonFacts.count(2, "title"))
        assertEquals("Soon", PersonFacts.yearLabel(null, today)); assertEquals("Soon", PersonFacts.yearLabel("2030", today))
        assertEquals("1975", PersonFacts.yearLabel("1975-08-15", today))
        assertEquals("Actor", PersonFacts.job("Acting"))
        val tabs = PersonFacts.tabs(listOf(credit("a", "A", "1"), credit("b", "B", "1", dept = "Directing"), credit("c", "C", "1", dept = "Directing")), "Acting")
        assertEquals("the person's own department first", listOf("Acting", "Directing"), tabs.map { it.first })
    }

    // ---------- discover: best of ----------

    @Test fun bestOfYearsAndDecades() {
        val y = BestOf.parse("2025|Action")!!
        assertEquals(2025, y.from); assertEquals(2025, y.to); assertEquals("Action", y.genre)
        assertEquals("Best of 2025", y.label)
        val d = BestOf.parse("2010s|")!!
        assertEquals(2010, d.from); assertEquals(2019, d.to); assertNull(d.genre)
        assertEquals("Best of the 2010s", d.label)
        assertNull(BestOf.parse("2015s")); assertNull(BestOf.parse("soon"))
        val choices = BestOf.choices(2026)
        assertEquals("2026", choices.first()); assertTrue("2000" in choices); assertFalse("1999" in choices)
        assertEquals(listOf("2010s", "2000s", "1990s", "1980s", "1970s", "1960s", "1950s"), choices.filter { it.endsWith("s") })

        assertEquals("Best Action Movies of 2025", BrowseSpec(TitleType.Movie, "best", "2025|Action").title)
        assertEquals("Best Series of the 1990s", BrowseSpec(TitleType.Series, "best", "1990s|").title)
        assertEquals(10, BrowseSpec(TitleType.Movie, "best", "1990s|").feeds().size)

        val st = DiscoverState(year = "2024", genre = "Drama")
        assertTrue("a year can be narrowed by genre", st.genreEnabled)
        assertEquals(BrowseSpec(TitleType.Movie, "best", "2024|Drama"), st.spec)
        assertEquals("Best of 2024", st.yearLabel)
        assertEquals("Any year", DiscoverState().yearLabel)
    }

    // ---------- WebDAV: audiobook and ebook folders ----------

    @Test fun webDavHidesFoldersWithoutVideos() = runBlocking {
        val server = MockWebServer()
        fun listing(dir: String, vararg entries: Pair<String, Boolean>) = MockResponse().setResponseCode(207).setBody(
            """<?xml version="1.0"?><d:multistatus xmlns:d="DAV:">
            <d:response><d:href>$dir</d:href><d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat></d:response>
            ${entries.joinToString("") { (name, folder) ->
                if (folder) """<d:response><d:href>$dir$name/</d:href><d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat></d:response>"""
                else """<d:response><d:href>$dir$name</d:href><d:propstat><d:prop><d:resourcetype/><d:getcontentlength>10</d:getcontentlength></d:prop></d:propstat></d:response>"""
            }}
            </d:multistatus>"""
        )
        var requests = 0
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(r: RecordedRequest): MockResponse {
                requests++
                return when (val p = r.path.orEmpty().substringBefore('?')) {
                    "/dav/" -> listing(p, "Audiobook" to true, "Show" to true, "Film" to true, "Books" to true)
                    "/dav/Audiobook/" -> listing(p, "01 Chapter.mp3" to false, "cover.jpg" to false)
                    "/dav/Show/" -> listing(p, "Season 1" to true)
                    "/dav/Show/Season%201/", "/dav/Show/Season 1/" -> listing(p, "E01.mkv" to false)
                    "/dav/Film/" -> listing(p, "Film.mp4" to false)
                    "/dav/Books/" -> listing(p, "Vol 1" to true)
                    "/dav/Books/Vol%201/", "/dav/Books/Vol 1/" -> listing(p, "book.epub" to false)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        val dav = WebDav(OkHttpClient(), MemorySecretStore())
        dav.connect(server.url("/dav/").toString(), "", "")
        val folders = dav.root()
        val keep = folders.filter { dav.hasVideos(it) }.map { it.name }
        assertEquals(listOf("Film", "Show"), keep.sorted())
        val before = requests
        folders.forEach { dav.hasVideos(it) }
        assertEquals("answers are remembered", before, requests)
        assertTrue("a file is never hidden", dav.hasVideos(SourceNode("x", "x.mkv", false, NodeStyle.File)))
        server.shutdown()
    }
}
