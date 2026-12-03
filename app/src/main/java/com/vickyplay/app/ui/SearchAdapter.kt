package com.vickyplay.app.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.vickyplay.app.R
import com.vickyplay.app.ui.theme.ThemeManager
import com.vickyplay.app.extractor.VideoItem

class SearchAdapter(
    private val onClick: (VideoItem) -> Unit,
    private val onLongClick: (VideoItem) -> Unit,
) : RecyclerView.Adapter<SearchAdapter.Holder>() {
    private val items = mutableListOf<VideoItem>()

    fun submit(list: List<VideoItem>, append: Boolean) {
        if (!append) items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_video, parent, false)
        ThemeManager.styleCard(view)
        return Holder(view)
    }

    override fun getItemCount() = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        holder.title.text = item.title
        holder.uploader.text = item.uploader
        holder.duration.text = formatDuration(item.duration)
        ThumbLoader.load(item.thumbnail, holder.thumbnail)
        holder.itemView.setOnClickListener { onClick(item) }
        holder.itemView.setOnLongClickListener {
            onLongClick(item)
            true
        }
    }

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val thumbnail: ImageView = view.findViewById(R.id.thumbnail)
        val title: TextView = view.findViewById(R.id.title)
        val uploader: TextView = view.findViewById(R.id.uploader)
        val duration: TextView = view.findViewById(R.id.duration)
    }

    companion object {
        fun formatDuration(seconds: Long): String {
            if (seconds <= 0) return ""
            val h = seconds / 3600
            val m = (seconds % 3600) / 60
            val s = seconds % 60
            return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
        }
    }
}
