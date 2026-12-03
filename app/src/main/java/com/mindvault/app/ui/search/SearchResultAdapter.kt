package com.mindvault.app.ui.search

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.mindvault.app.R
import com.mindvault.domain.model.SearchResult

class SearchResultAdapter : ListAdapter<SearchResult, RecyclerView.ViewHolder>(SearchResultDiffCallback()) {

    var onItemClickListener: ((SearchResult) -> Unit)? = null

    companion object {
        private const val TYPE_TEXT = 0
        private const val TYPE_IMAGE = 1
        private const val TYPE_CONTACT = 2
        private const val TYPE_SMS = 3
        private const val TYPE_CALENDAR = 4
        private const val TYPE_CALL_LOG = 5
    }

    override fun getItemViewType(position: Int): Int {
        return when (getItem(position)) {
            is SearchResult.TextResult -> TYPE_TEXT
            is SearchResult.ImageResult -> TYPE_IMAGE
            is SearchResult.ContactResult -> TYPE_CONTACT
            is SearchResult.SmsResult -> TYPE_SMS
            is SearchResult.CalendarResult -> TYPE_CALENDAR
            is SearchResult.CallLogResult -> TYPE_CALL_LOG
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return when (viewType) {
            TYPE_TEXT -> {
                val view = LayoutInflater.from(parent.context)
                    .inflate(R.layout.item_search_result, parent, false)
                TextViewHolder(view)
            }
            TYPE_IMAGE -> {
                val view = LayoutInflater.from(parent.context)
                    .inflate(R.layout.item_image_result, parent, false)
                ImageViewHolder(view)
            }
            TYPE_CONTACT -> {
                val view = LayoutInflater.from(parent.context)
                    .inflate(R.layout.item_contact_result, parent, false)
                ContactViewHolder(view)
            }
            TYPE_SMS -> {
                val view = LayoutInflater.from(parent.context)
                    .inflate(R.layout.item_sms_result, parent, false)
                SmsViewHolder(view)
            }
            TYPE_CALENDAR -> {
                val view = LayoutInflater.from(parent.context)
                    .inflate(R.layout.item_calendar_result, parent, false)
                CalendarViewHolder(view)
            }
            TYPE_CALL_LOG -> {
                val view = LayoutInflater.from(parent.context)
                    .inflate(R.layout.item_call_log_result, parent, false)
                CallLogViewHolder(view)
            }
            else -> throw IllegalArgumentException("Invalid view type")
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val searchResult = getItem(position)
        when (holder) {
            is TextViewHolder -> {
                val textResult = searchResult as SearchResult.TextResult
                holder.documentName.text = textResult.documentName
                holder.snippet.text = textResult.snippet
                holder.score.text = formatScore(textResult.relevanceScore)
                holder.resultKind.text = when {
                    textResult.documentMimeType.startsWith("video/", ignoreCase = true) -> "Video"
                    textResult.documentMimeType.contains("pdf", ignoreCase = true) -> "PDF"
                    else -> "Document"
                }
                holder.itemView.setOnClickListener {
                    onItemClickListener?.invoke(textResult)
                }
            }
            is ImageViewHolder -> {
                val imageResult = searchResult as SearchResult.ImageResult
                holder.documentName.text = imageResult.documentName
                holder.score.text = formatScore(imageResult.relevanceScore)
                holder.resultKind.text = "Photo"
                Glide.with(holder.itemView.context)
                    .load(imageResult.documentUri)
                    .into(holder.imageView)
                holder.itemView.setOnClickListener {
                    onItemClickListener?.invoke(imageResult)
                }
            }
            is ContactViewHolder -> {
                val contactResult = searchResult as SearchResult.ContactResult
                holder.contactName.text = contactResult.contactName
                holder.score.text = formatScore(contactResult.relevanceScore)
                holder.itemView.setOnClickListener {
                    onItemClickListener?.invoke(contactResult)
                }
            }
            is SmsViewHolder -> {
                val smsResult = searchResult as SearchResult.SmsResult
                holder.fromAddress.text = "SMS from: ${smsResult.fromAddress}"
                holder.snippet.text = smsResult.snippet
                holder.score.text = formatScore(smsResult.relevanceScore)
                holder.itemView.setOnClickListener {
                    onItemClickListener?.invoke(smsResult)
                }
            }
            is CalendarViewHolder -> {
                val calendarResult = searchResult as SearchResult.CalendarResult
                holder.eventTitle.text = calendarResult.eventTitle
                holder.eventDescription.text = calendarResult.eventDescription
                holder.score.text = formatScore(calendarResult.relevanceScore)
                holder.itemView.setOnClickListener {
                    onItemClickListener?.invoke(calendarResult)
                }
            }
            is CallLogViewHolder -> {
                val callLogResult = searchResult as SearchResult.CallLogResult
                holder.callDetails.text = callLogResult.callDetails
                holder.callType.text = "Type: ${callLogResult.callType}"
                holder.score.text = formatScore(callLogResult.relevanceScore)
                holder.itemView.setOnClickListener {
                    onItemClickListener?.invoke(callLogResult)
                }
            }
        }
    }

    private fun formatScore(score: Float): String {
        val normalized = score.coerceIn(0f, 1.25f)
        val pct = ((normalized.coerceAtMost(1f)) * 100).toInt()
        val label = when {
            normalized >= 0.92f -> "Best match"
            normalized >= 0.78f -> "Strong match"
            normalized >= 0.62f -> "Likely match"
            else -> "Possible match"
        }
        return "$label • $pct%"
    }

    class TextViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val documentName: TextView = itemView.findViewById(R.id.document_name)
        val resultKind: TextView = itemView.findViewById(R.id.result_kind)
        val snippet: TextView = itemView.findViewById(R.id.snippet)
        val score: TextView = itemView.findViewById(R.id.score)
    }

    class ImageViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val documentName: TextView = itemView.findViewById(R.id.document_name)
        val resultKind: TextView = itemView.findViewById(R.id.result_kind)
        val imageView: ImageView = itemView.findViewById(R.id.image_view)
        val score: TextView = itemView.findViewById(R.id.score)
    }

    class ContactViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val contactName: TextView = itemView.findViewById(R.id.contact_name)
        val score: TextView = itemView.findViewById(R.id.score)
    }

    class SmsViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val fromAddress: TextView = itemView.findViewById(R.id.from_address)
        val snippet: TextView = itemView.findViewById(R.id.snippet)
        val score: TextView = itemView.findViewById(R.id.score)
    }

    class CalendarViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val eventTitle: TextView = itemView.findViewById(R.id.event_title)
        val eventDescription: TextView = itemView.findViewById(R.id.event_description)
        val score: TextView = itemView.findViewById(R.id.score)
    }

    class CallLogViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val callDetails: TextView = itemView.findViewById(R.id.call_details)
        val callType: TextView = itemView.findViewById(R.id.call_type)
        val score: TextView = itemView.findViewById(R.id.score)
    }
}

class SearchResultDiffCallback : DiffUtil.ItemCallback<SearchResult>() {
    override fun areItemsTheSame(oldItem: SearchResult, newItem: SearchResult): Boolean {
        // Assuming documentId is unique across all SearchResult types for simplicity
        return when {
            oldItem is SearchResult.TextResult && newItem is SearchResult.TextResult -> oldItem.documentId == newItem.documentId
            oldItem is SearchResult.ImageResult && newItem is SearchResult.ImageResult -> oldItem.documentId == newItem.documentId
            oldItem is SearchResult.ContactResult && newItem is SearchResult.ContactResult -> oldItem.documentId == newItem.documentId
            oldItem is SearchResult.SmsResult && newItem is SearchResult.SmsResult -> oldItem.documentId == newItem.documentId
            oldItem is SearchResult.CalendarResult && newItem is SearchResult.CalendarResult -> oldItem.documentId == newItem.documentId
            oldItem is SearchResult.CallLogResult && newItem is SearchResult.CallLogResult -> oldItem.documentId == newItem.documentId
            else -> false
        }
    }

    override fun areContentsTheSame(oldItem: SearchResult, newItem: SearchResult): Boolean {
        return oldItem == newItem
    }
}
