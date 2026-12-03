package com.vickyplay.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.vickyplay.app.R
import com.vickyplay.app.data.FavItem
import com.vickyplay.app.data.FavouriteStore
import com.vickyplay.app.extractor.VideoItem
import com.vickyplay.app.playback.PlaybackService
import com.vickyplay.app.ui.theme.ThemeManager
import kotlinx.coroutines.launch

class FavouriteFragment : Fragment(R.layout.fragment_favourite) {

    private lateinit var adapter: FavouriteAdapter
    private lateinit var emptyText: TextView
    private var current: List<FavItem> = emptyList()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        ThemeManager.applyBackground(view)
        emptyText = view.findViewById(R.id.emptyText)

        adapter = FavouriteAdapter(::open, ::remove)
        val list = view.findViewById<RecyclerView>(R.id.list)
        list.layoutManager = LinearLayoutManager(requireContext())
        list.adapter = adapter

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                FavouriteStore.items.collect { items ->
                    current = items
                    adapter.submit(items)
                    emptyText.isVisible = items.isEmpty()
                }
            }
        }
    }

    private fun open(item: FavItem) {
        val ctx = requireContext()
        if (item.isAudio) {
            val queue = current.filter { it.isAudio }.map { it.toVideoItem() }
            val index = queue.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
            PlaybackService.playQueue(ctx, queue, index, true)
            startActivity(Intent(ctx, AudioPlayerActivity::class.java))
        } else {
            PlaybackService.play(ctx, item.id, item.title, item.uploader, item.thumbnail, false)
            startActivity(
                Intent(ctx, PlayerActivity::class.java)
                    .putExtra(PlayerActivity.EXTRA_ID, item.id)
                    .putExtra(PlayerActivity.EXTRA_TITLE, item.title)
                    .putExtra(PlayerActivity.EXTRA_UPLOADER, item.uploader)
                    .putExtra(PlayerActivity.EXTRA_THUMBNAIL, item.thumbnail)
                    .putExtra(PlayerActivity.EXTRA_AUDIO_ONLY, false),
            )
        }
    }

    private fun remove(item: FavItem) {
        FavouriteStore.remove(item.id)
    }

    private fun FavItem.toVideoItem() =
        VideoItem(id = id, title = title, uploader = uploader, thumbnail = thumbnail, duration = duration)

    override fun onStart() {
        super.onStart()
        ThemeManager.setBackgroundActive(view, !isHidden)
    }

    override fun onStop() {
        ThemeManager.setBackgroundActive(view, false)
        super.onStop()
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        ThemeManager.setBackgroundActive(view, !hidden)
    }
}
