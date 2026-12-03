package com.mindvault.app.ui.home

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.mindvault.app.R
import com.mindvault.domain.model.Insight

class InsightAdapter : ListAdapter<Insight, InsightAdapter.InsightViewHolder>(InsightDiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): InsightViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_insight, parent, false)
        return InsightViewHolder(view)
    }

    override fun onBindViewHolder(holder: InsightViewHolder, position: Int) {
        val insight = getItem(position)
        holder.bind(insight)
    }

    class InsightViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val title: TextView = itemView.findViewById(R.id.insight_title)
        private val summary: TextView = itemView.findViewById(R.id.insight_summary)

        fun bind(insight: Insight) {
            title.text = insight.title
            summary.text = insight.summary
        }
    }
}

class InsightDiffCallback : DiffUtil.ItemCallback<Insight>() {
    override fun areItemsTheSame(oldItem: Insight, newItem: Insight): Boolean {
        return oldItem.id == newItem.id
    }

    override fun areContentsTheSame(oldItem: Insight, newItem: Insight): Boolean {
        return oldItem == newItem
    }
}
