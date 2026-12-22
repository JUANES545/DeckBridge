package com.example.deckbridge.ui.deck

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.deckbridge.R
import com.example.deckbridge.data.deck.FunctionKey
import com.example.deckbridge.domain.deck.DeckGridButtonPersisted
import com.example.deckbridge.ui.touchClick

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FunctionKeyPicker(cell: DeckGridButtonPersisted, update: (DeckGridButtonPersisted) -> Unit) {
    Text(stringResource(R.string.hid_picker))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FunctionKey.all.forEach { key ->
            FilterChip(
                selected = cell.intentId == key.intentId,
                onClick = touchClick { update(key.assign(cell)) },
                label = { Text(key.label) },
            )
        }
    }
}
