package com.vickyplay.app.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.vickyplay.app.R
import com.vickyplay.app.ui.theme.ThemeManager
import com.vickyplay.app.data.FavItem
import com.vickyplay.app.util.Format

class FavouriteAdapter(
    private val onClick: (FavItem) -> Unit,
    private val onRemove: (FavItem) -> Unit,
) : RecyclerView.Adapter<FavouriteAdapter.Holder>() {

    private val items = mutableListOf<FavItem>()

    fun submit(list: List<FavItem>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_favourite, parent, false)
        ThemeManager.styleCard(view)
        return Holder(view)
    }

    override fun getItemCount() = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        holder.title.text = item.title
        holder.uploader.text = item.uploader
        holder.type.text = holder.type.context.getString(
            if (item.isAudio) R.string.audio_badge else R.string.video_badge,
        )
        holder.duration.text = Format.durationSeconds(item.duration)
        ThumbLoader.load(item.thumbnail, holder.thumbnail)
        holder.itemView.setOnClickListener { onClick(item) }
        holder.remove.setOnClickListener { onRemove(item) }
        holder.remove.contentDescription = holder.remove.context.getString(R.string.remove)
    }

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val thumbnail: ImageView = view.findViewById(R.id.thumbnail)
        val title: TextView = view.findViewById(R.id.title)
        val uploader: TextView = view.findViewById(R.id.uploader)
        val type: TextView = view.findViewById(R.id.type)
        val duration: TextView = view.findViewById(R.id.duration)
        val remove: ImageView = view.findViewById(R.id.remove)
    }
}
