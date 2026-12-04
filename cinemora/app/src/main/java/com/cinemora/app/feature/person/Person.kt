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
import com.cinemora.app.core.data.metadata.PersonDetails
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

/** An actor's or director's page: photo, short biography and their films and series. */
@Composable
fun PersonContent(state: PersonState, contentPadding: PaddingValues, onBack: () -> Unit, onRetry: () -> Unit, onOpen: (Title) -> Unit) {
    val s = Cinemora.spacing
    val c = MaterialTheme.colorScheme
    val p = state.person
    Box(Modifier.fillMaxSize().background(c.background)) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + s.xl)) {
            item("head") {
                Row(Modifier.statusBarsPadding().padding(start = s.screen, end = s.screen, top = 56.dp), verticalAlignment = Alignment.Bottom) {
                    Box(Modifier.width(120.dp).aspectRatio(2f / 3f).clip(MaterialTheme.shapes.medium).background(c.surfaceVariant)) {
                        if (p != null) Artwork(p.photo, p.name, Modifier.fillMaxSize()) else Shimmer(Modifier.fillMaxSize())
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        if (p == null) { Shimmer(Modifier.size(160.dp, 28.dp)); return@Column }
                        Text(p.name, style = MaterialTheme.typography.headlineSmall, color = c.onBackground)
                        p.department?.let { Text(if (it == "Acting") "Actor" else it, style = MaterialTheme.typography.labelLarge, color = c.primary) }
                        val born = listOfNotNull(p.birthday?.let { "Born $it" }, p.placeOfBirth).joinToString(" · ")
                        if (born.isNotEmpty()) Text(born, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
            when {
                state.error != null -> item { ErrorState(state.error, onRetry) }
                p == null -> Unit
                else -> {
                    if (!p.biography.isNullOrBlank()) item("bio") {
                        var expanded by rememberSaveable { mutableStateOf(false) }
                        Text(
                            p.biography, style = MaterialTheme.typography.bodyMedium, color = c.onBackground.copy(alpha = 0.9f),
                            maxLines = if (expanded) Int.MAX_VALUE else 5, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = s.screen, vertical = s.lg).animateContentSize().clickable { expanded = !expanded },
                        )
                    }
                    val movies = p.credits.filter { it.type == TitleType.Movie }
                    val series = p.credits.filter { it.type == TitleType.Series }
                    if (movies.isNotEmpty()) item("movies") { Grid("Films", movies, onOpen) }
                    if (series.isNotEmpty()) item("series") { Grid("Series", series, onOpen) }
                    if (movies.isEmpty() && series.isEmpty()) item {
                        Text("No well-known titles listed on TMDB.", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, modifier = Modifier.padding(s.screen))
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
private fun Grid(title: String, items: List<Title>, onOpen: (Title) -> Unit) {
    val s = Cinemora.spacing
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = s.lg)) {
        val columns = ((maxWidth - s.screen * 2 + s.md) / (s.poster - 14.dp + s.md)).toInt().coerceAtLeast(3)
        Column {
            SectionHeader(title, subtitle = "${items.size} titles")
            items.take(60).chunked(columns).forEach { row ->
                Row(Modifier.padding(horizontal = s.screen, vertical = s.sm), horizontalArrangement = Arrangement.spacedBy(s.md)) {
                    row.forEach { PosterCard(it, onClick = { onOpen(it) }, modifier = Modifier.weight(1f)) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Spacer(Modifier.height(s.sm))
        }
    }
}
