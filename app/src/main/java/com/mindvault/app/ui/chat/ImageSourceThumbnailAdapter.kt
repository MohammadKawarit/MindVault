package com.mindvault.app.ui.chat

import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.imageview.ShapeableImageView
import com.mindvault.app.R
import com.mindvault.domain.model.SourceInfo

class ImageSourceThumbnailAdapter(
    private val onClick: (SourceInfo) -> Unit
) : ListAdapter<SourceInfo, ImageSourceThumbnailAdapter.VH>(Diff()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_source_thumbnail, parent, false)
        return VH(view, onClick)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.bind(getItem(position))
    }

    class VH(itemView: View, private val onClick: (SourceInfo) -> Unit) :
        RecyclerView.ViewHolder(itemView) {
        private val image: ShapeableImageView = itemView.findViewById(R.id.source_thumbnail_image)

        fun bind(item: SourceInfo) {
            // Fast-path: system resolver loads thumbnail-ish content for media URIs.
            try {
                image.setImageURI(item.uri)
            } catch (_: Exception) {
                image.setImageURI(Uri.EMPTY)
                image.setImageResource(R.drawable.ic_image)
            }

            itemView.setOnClickListener { onClick(item) }
        }
    }

    private class Diff : DiffUtil.ItemCallback<SourceInfo>() {
        override fun areItemsTheSame(oldItem: SourceInfo, newItem: SourceInfo): Boolean {
            return oldItem.uri == newItem.uri && oldItem.mimeType == newItem.mimeType
        }

        override fun areContentsTheSame(oldItem: SourceInfo, newItem: SourceInfo): Boolean {
            return oldItem == newItem
        }
    }
}
