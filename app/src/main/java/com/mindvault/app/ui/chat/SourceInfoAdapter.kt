package com.mindvault.app.ui.chat

import android.content.Intent
import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.mindvault.app.R
import com.mindvault.domain.model.SourceInfo

class SourceInfoAdapter : ListAdapter<SourceInfo, SourceInfoAdapter.SourceInfoViewHolder>(SourceInfoDiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SourceInfoViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_source_info, parent, false)
        return SourceInfoViewHolder(view)
    }

    override fun onBindViewHolder(holder: SourceInfoViewHolder, position: Int) {
        val sourceInfo = getItem(position)
        holder.bind(sourceInfo)
    }

    class SourceInfoViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val sourceTitle: TextView = itemView.findViewById(R.id.source_title)
        private val sourceSnippet: TextView = itemView.findViewById(R.id.source_snippet)
        private val sourceScore: TextView = itemView.findViewById(R.id.source_score)
        private val sourceThumbnail: ImageView = itemView.findViewById(R.id.source_thumbnail)

        fun bind(sourceInfo: SourceInfo) {
            sourceTitle.text = sourceInfo.title
            sourceSnippet.text = sourceInfo.snippet ?: "Click to view"
            sourceInfo.score?.let {
                sourceScore.text = String.format("Score: %.2f", it)
            } ?: run {
                sourceScore.visibility = View.GONE
            }

            // Show thumbnail for images in chat sources
            if (sourceInfo.mimeType.startsWith("image/", ignoreCase = true)) {
                sourceThumbnail.visibility = View.VISIBLE
                try {
                    sourceThumbnail.setImageURI(sourceInfo.uri)
                } catch (_: Exception) {
                    // If loading fails, keep placeholder background
                    sourceThumbnail.setImageDrawable(null)
                }
            } else {
                sourceThumbnail.visibility = View.GONE
                sourceThumbnail.setImageDrawable(null)
            }

            itemView.setOnClickListener {
                try {
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(sourceInfo.uri, sourceInfo.mimeType)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    itemView.context.startActivity(intent)
                } catch (e: Exception) {
                    // Handle error opening URI
                }
            }
        }
    }
}

class SourceInfoDiffCallback : DiffUtil.ItemCallback<SourceInfo>() {
    override fun areItemsTheSame(oldItem: SourceInfo, newItem: SourceInfo): Boolean {
        return oldItem.uri == newItem.uri && oldItem.title == newItem.title
    }

    override fun areContentsTheSame(oldItem: SourceInfo, newItem: SourceInfo): Boolean {
        return oldItem == newItem
    }
}
