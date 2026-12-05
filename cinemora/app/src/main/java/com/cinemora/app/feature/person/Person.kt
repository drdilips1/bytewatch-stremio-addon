package com.cinemora.app.feature.person

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cinemora.app.core.data.metadata.PersonCredit
import com.cinemora.app.core.data.metadata.PersonDetails
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextAlign
import java.time.LocalDate
import java.time.Period
import com.cinemora.app.core.data.metadata.Tmdb
import com.cinemora.app.core.design.Cinemora
import com.cinemora.app.core.design.components.Artwork
import com.cinemora.app.core.design.components.ErrorState
import com.cinemora.app.core.design.components.PosterCard
import com.cinemora.app.core.design.components.SectionHeader
import com.cinemora.app.core.design.components.Shimmer
import com.cinemora.app.core.model.Title
import com.cinemora.app.core.model.TitleType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class PersonState(val loading: Boolean = true, val error: String? = null, val person: PersonDetails? = null)

class PersonViewModel(private val tmdb: Tmdb, private val id: Int) : ViewModel() {
    private val _state = MutableStateFlow(PersonState())
    val state: StateFlow<PersonState> = _state

    init { load() }

    fun load() {
        _state.value = PersonState()
        viewModelScope.launch {
            _state.value = try { PersonState(loading = false, person = tmdb.person(id)) } catch (e: Exception) { PersonState(loading = false, error = e.message ?: "Network error") }
        }
    }
}

/** Plain facts worked out from a person's TMDB record, kept apart from the UI so they can be tested. */
object PersonFacts {
    private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    /** "1940-11-12" → "12 Nov 1940"; anything else is shown as it is. */
    fun date(iso: String): String {
        val p = iso.split('-')
        val m = p.getOrNull(1)?.toIntOrNull()
        return if (p.size == 3 && m != null && m in 1..12) "${p[2].trimStart('0')} ${MONTHS[m - 1]} ${p[0]}" else iso
    }

    /** Age today, or age at death. Null without a full birth date. */
    fun age(birthday: String?, deathday: String?, today: LocalDate = LocalDate.now()): Int? {
        val born = birthday?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
        val end = deathday?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: today
        return Period.between(born, end).years.takeIf { it >= 0 }
    }

    /** "Age 63 · Born 12 Nov 1960" or "Born 12 Nov 1940 · Died 27 Jul 1992, aged 51". */
    fun lifeLine(birthday: String?, deathday: String?, today: LocalDate = LocalDate.now()): String? {
        val age = age(birthday, deathday, today)
        return when {
            birthday == null -> deathday?.let { "Died ${date(it)}" }
            deathday != null -> "Born ${date(birthday)} · Died ${date(deathday)}" + (age?.let { ", aged $it" } ?: "")
            else -> listOfNotNull(age?.let { "Age $it" }, "Born ${date(birthday)}").joinToString(" · ")
        }
    }

    /** "1973–1992", "2019–now" or a single year, from the dated credits. */
    fun yearsActive(credits: List<PersonCredit>, deathday: String?, today: LocalDate = LocalDate.now()): String? {
        val years = credits.mapNotNull { it.year?.take(4)?.toIntOrNull() }.filter { it <= today.year }
        val first = years.minOrNull() ?: return null
        val last = years.max()
        return when {
            first == last -> "$first"
            deathday == null && last >= today.year - 1 -> "$first–now"
            else -> "$first–$last"
        }
    }

    fun job(department: String?): String? = when (department) {
        null -> null
        "Acting" -> "Actor"
        "Directing" -> "Director"
        "Writing" -> "Writer"
        "Production" -> "Producer"
        "Sound" -> "Music"
        "Camera" -> "Cinematography"
        else -> department
    }

    /** "1 title", "2 titles". */
    fun count(n: Int, one: String, many: String = one + "s") = "$n ${if (n == 1) one else many}"

    /** Filmography tabs: the main department first, then the others by size. */
    fun tabs(credits: List<PersonCredit>, main: String?): List<Pair<String, List<PersonCredit>>> =
        credits.groupBy { it.department }.toList().sortedWith(compareByDescending<Pair<String, List<PersonCredit>>> { it.first == main }.thenByDescending { it.second.size })

    /** The year column: blank or future dates read "Soon". */
    fun yearLabel(year: String?, today: LocalDate = LocalDate.now()): String {
        val y = year?.take(4)?.toIntOrNull() ?: return "Soon"
        return if (y > today.year) "Soon" else "$y"
    }
}

/** An actor's or director's page, laid out symmetrically: photo, name and facts centred, then their work. */
@Composable
fun PersonContent(state: PersonState, contentPadding: PaddingValues, onBack: () -> Unit, onRetry: () -> Unit, onOpen: (Title) -> Unit) {
    val s = Cinemora.spacing
    val c = MaterialTheme.colorScheme
    val p = state.person
    var tab by rememberSaveable { mutableStateOf<String?>(null) }
    Box(Modifier.fillMaxSize().background(c.background)) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + s.xl)) {
            item("head") {
                Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(c.primary.copy(alpha = 0.16f), c.background)))) {
                    Column(
                        Modifier.fillMaxWidth().statusBarsPadding().padding(start = s.screen, end = s.screen, top = 52.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier.size(164.dp).clip(CircleShape).background(c.surfaceVariant)
                                .border(BorderStroke(2.dp, c.primary.copy(alpha = 0.5f)), CircleShape),
                        ) { if (p != null) Artwork(p.photo, p.name, Modifier.fillMaxSize()) else Shimmer(Modifier.fillMaxSize()) }
                        Spacer(Modifier.height(16.dp))
                        if (p == null) { Shimmer(Modifier.size(180.dp, 28.dp)); return@Column }
                        Text(p.name, style = MaterialTheme.typography.headlineMedium, color = c.onBackground, textAlign = TextAlign.Center)
                        PersonFacts.job(p.department)?.let {
                            Text(it.uppercase(), style = MaterialTheme.typography.labelLarge, color = c.primary, modifier = Modifier.padding(top = 4.dp))
                        }
                        PersonFacts.lifeLine(p.birthday, p.deathday)?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
                        }
                        p.placeOfBirth?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                }
            }
            when {
                state.error != null -> item { ErrorState(state.error, onRetry) }
                p == null -> Unit
                else -> {
                    val titles = p.filmography.map { it.title }.distinctBy { it.id }.ifEmpty { p.credits }
                    val films = titles.count { it.type == TitleType.Movie }
                    val series = titles.count { it.type == TitleType.Series }
                    item("facts") {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = s.screen, vertical = s.lg).clip(MaterialTheme.shapes.large)
                                .background(c.surfaceVariant.copy(alpha = 0.5f)).padding(vertical = 14.dp),
                        ) {
                            Fact("$films", if (films == 1) "Film" else "Films", Modifier.weight(1f))
                            Fact("$series", "Series", Modifier.weight(1f))
                            Fact(PersonFacts.yearsActive(p.filmography, p.deathday) ?: "—", "Active", Modifier.weight(1.3f))
                            Fact(p.department ?: "—", "Known for", Modifier.weight(1.2f))
                        }
                    }
                    if (!p.biography.isNullOrBlank()) item("bio") {
                        var expanded by rememberSaveable { mutableStateOf(false) }
                        Column(
                            Modifier.fillMaxWidth().padding(horizontal = s.screen).animateContentSize().clickable { expanded = !expanded },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                p.biography, style = MaterialTheme.typography.bodyMedium, color = c.onBackground.copy(alpha = 0.9f),
                                maxLines = if (expanded) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis,
                            )
                            Text(if (expanded) "Less" else "Read more", style = MaterialTheme.typography.labelLarge, color = c.primary, modifier = Modifier.padding(vertical = 8.dp))
                        }
                    }
                    if (p.knownFor.isNotEmpty()) item("known") {
                        Column(Modifier.padding(top = s.lg)) {
                            SectionHeader("Known for")
                            LazyRow(contentPadding = PaddingValues(horizontal = s.screen), horizontalArrangement = Arrangement.spacedBy(s.md)) {
                                items(p.knownFor, key = { it.id }) { PosterCard(it, onClick = { onOpen(it) }, width = s.poster - 14.dp) }
                            }
                        }
                    }
                    val tabs = PersonFacts.tabs(p.filmography, p.department)
                    if (tabs.isNotEmpty()) {
                        val current = tabs.firstOrNull { it.first == tab } ?: tabs.first()
                        item("filmTitle") {
                            Column(Modifier.padding(top = s.xl)) {
                                SectionHeader("Filmography", subtitle = PersonFacts.count(p.filmography.distinctBy { it.title.id }.size, "title"))
                                if (tabs.size > 1) Row(
                                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = s.screen),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                ) {
                                    tabs.forEach { (dept, list) ->
                                        val on = dept == current.first
                                        Text(
                                            "$dept · ${list.size}", style = MaterialTheme.typography.labelLarge,
                                            color = if (on) c.onPrimary else c.onSurface,
                                            modifier = Modifier.clip(CircleShape).background(if (on) c.primary else c.surfaceVariant)
                                                .clickable { tab = dept }.padding(horizontal = 14.dp, vertical = 8.dp),
                                        )
                                    }
                                }
                                Spacer(Modifier.height(s.sm))
                            }
                        }
                        items(current.second, key = { "f:${current.first}:${it.title.id}" }) { CreditRow(it) { onOpen(it.title) } }
                    } else if (p.credits.isEmpty()) item {
                        Text("No titles listed on TMDB.", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, modifier = Modifier.padding(s.screen))
                    }
                }
            }
        }
        IconButton(
            onClick = onBack,
            modifier = Modifier.statusBarsPadding().padding(start = 8.dp, top = 4.dp).clip(CircleShape).background(c.surface.copy(alpha = 0.7f)),
        ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = c.onSurface) }
    }
}

@Composable
private fun Fact(value: String, label: String, modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    Column(modifier.padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleMedium, color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        Text(label, style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, maxLines = 1)
    }
}

/** One line of the filmography: year, title with the role under it, and a small cover. */
@Composable
private fun CreditRow(credit: PersonCredit, onClick: () -> Unit) {
    val s = Cinemora.spacing
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = s.screen, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            PersonFacts.yearLabel(credit.year), style = MaterialTheme.typography.labelLarge, color = c.primary,
            modifier = Modifier.width(48.dp),
        )
        Box(Modifier.width(40.dp).aspectRatio(2f / 3f).clip(MaterialTheme.shapes.small).background(c.surfaceVariant)) {
            Artwork(credit.title.poster, credit.title.name, Modifier.fillMaxSize())
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(credit.title.name, style = MaterialTheme.typography.bodyLarge, color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = listOfNotNull(credit.role?.takeIf { it.isNotBlank() }, if (credit.title.type == TitleType.Series) "Series" else null).joinToString(" · ")
            if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
