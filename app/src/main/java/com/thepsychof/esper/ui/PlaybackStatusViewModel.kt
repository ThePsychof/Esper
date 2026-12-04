package com.thepsychof.esper.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.thepsychof.esper.data.ContinueWatchingItem
import com.thepsychof.esper.data.DatabaseProvider
import com.thepsychof.esper.data.PlaybackRepository
import com.thepsychof.esper.data.WatchState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class PlaybackStatusViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = PlaybackRepository(DatabaseProvider.get(application))
    val continueWatching = repository.observeContinueWatching().stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList<ContinueWatchingItem>(),
    )

    fun setState(item: ContinueWatchingItem, state: WatchState) = viewModelScope.launch {
        repository.setState(
            item.mediaFile.id,
            state,
            item.status.positionMs,
            item.status.durationMs,
        )
    }
}
