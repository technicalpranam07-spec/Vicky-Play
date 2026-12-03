package com.vickyplay.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.vickyplay.app.R
import com.vickyplay.app.extractor.Extractor
import com.vickyplay.app.extractor.VideoItem
import com.vickyplay.app.playback.PlaybackService
import com.vickyplay.app.ui.theme.ThemeManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.Page

class AudioFragment : Fragment(R.layout.fragment_audio) {

    private lateinit var adapter: AudioAdapter
    private lateinit var progress: ProgressBar
    private lateinit var emptyText: TextView

    private var searchNext: Page? = null
    private var query = DEFAULT_QUERY
    private var loading = false
    private var hasMore = true

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        ThemeManager.applyBackground(view)
        progress = view.findViewById(R.id.progress)
        emptyText = view.findViewById(R.id.emptyText)

        adapter = AudioAdapter(::playQueue)
        val list = view.findViewById<RecyclerView>(R.id.list)
        list.layoutManager = GridLayoutManager(requireContext(), 2)
        list.adapter = adapter

        val searchInput = view.findViewById<EditText>(R.id.searchInput)
        view.findViewById<ImageView>(R.id.searchButton).setOnClickListener {
            hideKeyboard(searchInput)
            startSearch(searchInput.text.toString())
        }
        searchInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                hideKeyboard(searchInput)
                startSearch(searchInput.text.toString())
                true
            } else {
                false
            }
        }

        list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (dy <= 0) return
                val lm = rv.layoutManager as? GridLayoutManager ?: return
                if (lm.findLastVisibleItemPosition() >= adapter.itemCount - 4) loadMore()
            }
        })

        load(reset = true)
    }

    private fun startSearch(raw: String) {
        val text = raw.trim()
        query = text.ifBlank { DEFAULT_QUERY }
        searchNext = null
        hasMore = true
        adapter.submit(emptyList(), append = false)
        load(reset = true)
    }

    private fun loadMore() {
        if (loading || !hasMore) return
        load(reset = false)
    }

    private fun load(reset: Boolean) {
        if (loading) return
        loading = true
        if (reset) {
            emptyText.isVisible = false
            progress.isVisible = adapter.itemCount == 0
        }
        val nextSnapshot = searchNext
        val q = query

        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (reset) {
                        val page = Extractor.searchMusic(q)
                        searchNext = page.next
                        page.items
                    } else {
                        if (nextSnapshot == null) {
                            emptyList()
                        } else {
                            val page = Extractor.searchMusicNext(q, nextSnapshot)
                            searchNext = page.next
                            page.items
                        }
                    }
                }
            }

            loading = false
            progress.isVisible = false
            result.onSuccess { items ->
                if (!reset && items.isEmpty()) {
                    hasMore = false
                } else {
                    adapter.submit(items, append = !reset)
                    if (!reset) hasMore = searchNext != null
                }
                emptyText.isVisible = adapter.itemCount == 0
            }.onFailure {
                emptyText.text = getString(R.string.error_loading)
                emptyText.isVisible = adapter.itemCount == 0
                hasMore = true
            }
        }
    }

    private fun playQueue(items: List<VideoItem>, index: Int) {
        val ctx = requireContext()
        PlaybackService.playQueue(ctx, items, index, true)
        startActivity(Intent(ctx, AudioPlayerActivity::class.java))
    }

    private fun hideKeyboard(input: EditText) {
        input.clearFocus()
        val imm = requireContext().getSystemService(InputMethodManager::class.java)
        imm?.hideSoftInputFromWindow(input.windowToken, 0)
    }

    private companion object {
        const val DEFAULT_QUERY = "trending songs"
    }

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
