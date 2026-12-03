package com.vickyplay.app.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.vickyplay.app.R
import com.vickyplay.app.extractor.VideoItem
import com.vickyplay.app.ui.theme.ThemeManager
import com.vickyplay.app.util.Format

class VideoAdapter(
    private val layoutRes: Int,
    private val onClick: (VideoItem) -> Unit,
    private val onLongClick: ((VideoItem) -> Unit)? = null,
) : RecyclerView.Adapter<VideoAdapter.Holder>() {

    private val items = mutableListOf<VideoItem>()

    fun submit(list: List<VideoItem>, append: Boolean) {
        if (!append) items.clear()
        val known = items.mapTo(HashSet()) { it.id }
        list.forEach { if (known.add(it.id)) items.add(it) }
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context).inflate(layoutRes, parent, false)
        ThemeManager.styleCard(view)
        return Holder(view)
    }

    override fun getItemCount() = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        holder.title.text = item.title
        holder.uploader.text = item.uploader
        holder.duration.text = Format.durationSeconds(item.duration)
        ThumbLoader.load(item.thumbnail, holder.thumbnail)
        holder.itemView.setOnClickListener { onClick(item) }
        if (onLongClick != null) {
            holder.itemView.setOnLongClickListener {
                onLongClick.invoke(item)
                true
            }
        } else {
            holder.itemView.setOnLongClickListener(null)
            holder.itemView.isLongClickable = false
        }
    }

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val thumbnail: ImageView = view.findViewById(R.id.thumbnail)
        val title: TextView = view.findViewById(R.id.title)
        val uploader: TextView = view.findViewById(R.id.uploader)
        val duration: TextView = view.findViewById(R.id.duration)
    }
}
