package com.vickyplay.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.vickyplay.app.R
import com.vickyplay.app.extractor.Extractor
import com.vickyplay.app.extractor.SearchPage
import com.vickyplay.app.extractor.VideoItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private lateinit var adapter: SearchAdapter
    private lateinit var searchInput: EditText
    private lateinit var progress: ProgressBar
    private lateinit var emptyText: TextView
    private lateinit var list: RecyclerView

    private var query: String? = null
    private var nextPage: org.schabi.newpipe.extractor.Page? = null
    private var loading = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        searchInput = findViewById(R.id.searchInput)
        progress = findViewById(R.id.progress)
        emptyText = findViewById(R.id.emptyText)
        list = findViewById(R.id.list)

        adapter = SearchAdapter(
            onClick = { openPlayer(it, audioOnly = false) },
            onLongClick = { showOptions(it) },
        )
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter
        list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (!recyclerView.canScrollVertically(1)) loadMore()
            }
        })

        findViewById<Button>(R.id.searchButton).setOnClickListener { startSearch() }
        searchInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                startSearch()
                true
            } else {
                false
            }
        }

        requestNotificationPermission()
        emptyText.visibility = TextView.VISIBLE
    }

    private fun startSearch() {
        val text = searchInput.text.toString().trim()
        if (text.isEmpty()) return
        hideKeyboard()
        query = text
        nextPage = null
        setLoading(true)
        emptyText.visibility = TextView.GONE
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { Extractor.search(text) } }
                .onSuccess { page ->
                    applyPage(page, append = false)
                    if (page.items.isEmpty()) emptyText.visibility = TextView.VISIBLE
                }
                .onFailure { showError(it) }
            setLoading(false)
        }
    }

    private fun loadMore() {
        val q = query ?: return
        val page = nextPage ?: return
        if (loading) return
        setLoading(true)
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { Extractor.searchNext(q, page) } }
                .onSuccess { applyPage(it, append = true) }
                .onFailure { showError(it) }
            setLoading(false)
        }
    }

    private fun applyPage(page: SearchPage, append: Boolean) {
        nextPage = page.next
        adapter.submit(page.items, append)
    }

    private fun setLoading(value: Boolean) {
        loading = value
        progress.visibility = if (value) ProgressBar.VISIBLE else ProgressBar.GONE
    }

    private fun showOptions(item: VideoItem) {
        AlertDialog.Builder(this)
            .setTitle(item.title)
            .setItems(arrayOf(getString(R.string.play_video), getString(R.string.play_audio))) { _, which ->
                openPlayer(item, audioOnly = which == 1)
            }
            .show()
    }

    private fun openPlayer(item: VideoItem, audioOnly: Boolean) {
        PlayerActivity.start(this, item, audioOnly)
    }

    private fun showError(t: Throwable) {
        Toast.makeText(this, t.message ?: getString(R.string.error_generic), Toast.LENGTH_LONG).show()
    }

    private fun hideKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
        imm.hideSoftInputFromWindow(searchInput.windowToken, 0)
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
