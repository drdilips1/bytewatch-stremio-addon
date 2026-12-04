package com.cinemora.app.core.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cinemora.app.core.design.Cinemora

/** A round photo with a name and a role line (character, job or department). */
@Composable
fun PersonCard(name: String, role: String?, photo: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Column(modifier.width(96.dp).pressable(onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(84.dp).clip(CircleShape).background(c.surfaceVariant), contentAlignment = Alignment.Center) {
            if (photo != null) Artwork(photo, name, Modifier.size(84.dp), showFallbackText = false)
            else Text(name.split(' ').mapNotNull { it.firstOrNull()?.uppercase() }.take(2).joinToString(""), style = MaterialTheme.typography.titleMedium, color = c.onSurfaceVariant)
        }
        Text(name, style = MaterialTheme.typography.labelLarge, color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
        if (!role.isNullOrBlank()) {
            Text(role, style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        }
    }
}

data class PersonItem(val id: Int, val name: String, val role: String?, val photo: String?)

@Composable
fun PeopleRow(title: String, people: List<PersonItem>, onPerson: (Int) -> Unit, modifier: Modifier = Modifier) {
    val s = Cinemora.spacing
    Column(modifier) {
        SectionHeader(title)
        LazyRow(contentPadding = PaddingValues(horizontal = s.screen), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(people, key = { "${it.id}-${it.role}" }) { p -> PersonCard(p.name, p.role, p.photo, { onPerson(p.id) }) }
        }
    }
}
