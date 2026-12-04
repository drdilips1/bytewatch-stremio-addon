package com.cinemora.app.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cinemora.app.core.data.library.LibraryRepository
import com.cinemora.app.core.design.Cinemora
import com.cinemora.app.core.design.components.EmptyState
import com.cinemora.app.core.design.components.Pill
import com.cinemora.app.core.design.components.PosterCard
import com.cinemora.app.core.design.components.ScreenTitle
import com.cinemora.app.core.design.components.Segmented
import com.cinemora.app.core.model.Title
import com.cinemora.app.core.model.TitleType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

enum class Shelf(val label: String) { Watchlist("Watchlist"), Favourites("Favourites") }

data class LibraryState(
    val shelf: Shelf = Shelf.Watchlist,
    val filter: TitleType? = null,
    val watchlist: List<Title> = emptyList(),
    val favourites: List<Title> = emptyList(),
) {
    val visible: List<Title>
        get() = (if (shelf == Shelf.Watchlist) watchlist else favourites).filter { filter == null || it.type == filter }
}

class LibraryViewModel(library: LibraryRepository) : ViewModel() {
    private val ui = MutableStateFlow(LibraryState())
    val state: StateFlow<LibraryState> = combine(ui, library.watchlist, library.favourites) { u, w, f -> u.copy(watchlist = w, favourites = f) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryState())

    fun setShelf(s: Shelf) { ui.value = ui.value.copy(shelf = s) }
    fun setFilter(t: TitleType?) { ui.value = ui.value.copy(filter = t) }
}

@Composable
fun LibraryContent(
    state: LibraryState,
    contentPadding: PaddingValues,
    onShelf: (Shelf) -> Unit,
    onFilter: (TitleType?) -> Unit,
    onOpen: (Title) -> Unit,
    onDiscover: () -> Unit,
) {
    val s = Cinemora.spacing
    LazyVerticalGrid(
        columns = GridCells.Adaptive(s.poster - 14.dp),
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = s.screen, end = s.screen, bottom = contentPadding.calculateBottomPadding() + s.xl),
        horizontalArrangement = Arrangement.spacedBy(s.md),
        verticalArrangement = Arrangement.spacedBy(s.lg),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                ScreenTitle("Library", inset = false)
                Segmented(Shelf.entries, state.shelf, { it.label }, onShelf, Modifier.fillMaxWidth())
                Row(Modifier.padding(top = s.md), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("All", state.filter == null, { onFilter(null) })
                    TitleType.entries.forEach { t -> Pill(t.label, state.filter == t, { onFilter(t) }) }
                }
            }
        }
        if (state.visible.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                if (state.shelf == Shelf.Watchlist) {
                    EmptyState(Icons.Filled.Add, "Your watchlist is empty", "Tap “Add to Watchlist” on any title to keep it here.", actionLabel = "Discover", onAction = onDiscover)
                } else {
                    EmptyState(Icons.Filled.Favorite, "No favourites yet", "Tap the heart on a title you love.", actionLabel = "Discover", onAction = onDiscover)
                }
            }
        }
        items(state.visible, key = { it.id }) { PosterCard(it, onClick = { onOpen(it) }) }
    }
}
