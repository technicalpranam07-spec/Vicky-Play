package com.vickyplay.app.ui

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.view.HapticFeedbackConstants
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
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.vickyplay.app.R
import com.vickyplay.app.extractor.Extractor
import com.vickyplay.app.extractor.HomeCursor
import com.vickyplay.app.extractor.VideoItem
import com.vickyplay.app.playback.PlaybackService
import com.vickyplay.app.ui.theme.ThemeManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.Page

class HomeFragment : Fragment(R.layout.fragment_home) {

    private lateinit var adapter: VideoAdapter
    private lateinit var list: RecyclerView
    private lateinit var progress: ProgressBar
    private lateinit var emptyText: TextView

    private var homeCursor: HomeCursor? = null
    private var searchNext: Page? = null
    private var searchQuery: String? = null
    private var loading = false
    private var hasMore = true

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        ThemeManager.applyBackground(view)
        list = view.findViewById(R.id.list)
        progress = view.findViewById(R.id.progress)
        emptyText = view.findViewById(R.id.emptyText)

        adapter = VideoAdapter(R.layout.item_video_large, ::openVideo)
        list.layoutManager = LinearLayoutManager(requireContext())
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

        val brandTitle = view.findViewById<TextView>(R.id.brandTitle)
        if (ThemeManager.isVr(requireContext())) {
            val label = SpannableString(getString(R.string.brand))
            val split = label.indexOf(" ")
            label.setSpan(
                ForegroundColorSpan(Color.parseColor("#E9E9F4")),
                0,
                split.coerceAtLeast(0),
                SpannableString.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
            label.setSpan(
                ForegroundColorSpan(ThemeManager.accent(requireContext())),
                (split + 1).coerceAtMost(label.length),
                label.length,
                SpannableString.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
            brandTitle.text = label
        }
        brandTitle.setOnLongClickListener { brand ->
            brand.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            startActivity(Intent(requireContext(), DjModeActivity::class.java))
            true
        }

        list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (dy <= 0) return
                val lm = rv.layoutManager as? LinearLayoutManager ?: return
                if (lm.findLastVisibleItemPosition() >= adapter.itemCount - 4) loadMore()
            }
        })

        load(reset = true)
    }

    private fun startSearch(raw: String) {
        val query = raw.trim()
        searchQuery = query.ifBlank { null }
        homeCursor = null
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
        val query = searchQuery
        val cursorSnapshot = homeCursor
        val nextSnapshot = searchNext

        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (query == null) {
                        if (reset) {
                            val page = Extractor.homeFirst()
                            homeCursor = page.cursor
                            page.items
                        } else {
                            if (cursorSnapshot == null) {
                                emptyList()
                            } else {
                                val page = Extractor.homeMore(cursorSnapshot)
                                homeCursor = page.cursor
                                page.items
                            }
                        }
                    } else {
                        if (reset) {
                            val page = Extractor.search(query)
                            searchNext = page.next
                            page.items
                        } else {
                            if (nextSnapshot == null) {
                                emptyList()
                            } else {
                                val page = Extractor.searchNext(query, nextSnapshot)
                                searchNext = page.next
                                page.items
                            }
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
                    if (!reset && items.isNotEmpty()) {
                        val noCursor = if (query == null) {
                            homeCursor?.let { it.musicNext == null && it.trendNext == null } ?: true
                        } else {
                            searchNext == null
                        }
                        hasMore = !noCursor
                    }
                }
                emptyText.isVisible = adapter.itemCount == 0
            }.onFailure {
                emptyText.text = getString(R.string.error_loading)
                emptyText.isVisible = adapter.itemCount == 0
                hasMore = true
            }
        }
    }

    private fun openVideo(item: VideoItem) {
        val ctx = requireContext()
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

    private fun hideKeyboard(input: EditText) {
        input.clearFocus()
        val imm = requireContext().getSystemService(InputMethodManager::class.java)
        imm?.hideSoftInputFromWindow(input.windowToken, 0)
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
